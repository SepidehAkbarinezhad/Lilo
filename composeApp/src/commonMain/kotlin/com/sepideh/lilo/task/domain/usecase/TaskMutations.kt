package com.sepideh.lilo.task.domain.usecase

import com.sepideh.lilo.core.domain.images.ImageStore
import com.sepideh.lilo.core.domain.images.ImageSource
import com.sepideh.lilo.task.domain.model.SaveTaskResult
import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.task.domain.reminder.asReminder
import com.sepideh.lilo.task.domain.reminder.nextOccurrence
import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.domain.reminder.ReminderScheduler
import com.sepideh.lilo.task.domain.repository.TaskRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Orders task commits with reminder validation, delivery and scheduling, independently of screens. */
@OptIn(ExperimentalTime::class)
class TaskMutations(
    private val repository: TaskRepository,
    private val scheduler: ReminderScheduler,
    private val imageStore: ImageStore? = null,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val notificationsEnabled: suspend () -> Boolean = { true },
) {
    // Room transactions alone cannot order a read/modify/write with OS notification side effects.
    // Whole-list reconciliation and the notification preference also cross task boundaries.
    // File imports and cleanup do not participate in this critical section.
    private val mutex = Mutex()

    val supportsMonthlyReminders: Boolean get() = scheduler.supportsMonthlyReminders

    fun nextReminderAtForSave(task: Task, previous: Task?): Long? {
        val at = task.reminderAt ?: return null
        val zone = requireNotNull(task.reminderTimeZoneId)
        val unchanged = previous?.reminderAt == at && previous.repeatRule == task.repeatRule &&
            previous.reminderTimeZoneId == zone && previous.monthlyAnchor == task.monthlyAnchor
        val next = nextOccurrence(at, task.repeatRule, zone, now(), task.monthlyAnchor)
        if (task.repeatRule == RepeatRule.MONTHLY && !supportsMonthlyReminders) {
            // An unsupported platform can retain an existing rule when editing task content.
            require(unchanged) { "Monthly reminders are not supported on this platform yet" }
            return null
        }
        if (next == null && !unchanged) throw ExpiredReminderException()
        return next
    }

    suspend fun save(
        task: Task,
        scheduleReminder: Boolean = true,
        selectedImages: List<ImageSource>? = null,
    ): SaveTaskResult {
        require(task.title.isNotBlank())
        if (task.reminderAt != null) TimeZone.of(requireNotNull(task.reminderTimeZoneId))
        val importedImages = selectedImages?.let { requireNotNull(imageStore).importImages(it) }.orEmpty()
        var committed = false
        var obsoleteImages = emptyList<String>()
        try {
            return mutex.withLock {
                // Re-read after import: another caller may have completed, edited or deleted the task.
                val previousTask = task.id?.let { requireNotNull(repository.getTaskById(it)) { "Task no longer exists" } }
                // The form's permission preflight can become stale while importing or waiting for the lock.
                nextReminderAtForSave(task, previousTask)
                val retainedImages = if (previousTask == null) task.imageNames else
                    task.imageNames.filter { it in previousTask.imageNames }
                val taskToSave = task.copy(
                    done = previousTask?.done ?: task.done,
                    imageNames = retainedImages + importedImages,
                )
                // Once persistence starts, finish its side effects even if the caller closes.
                // Mark ownership inside this context, before cancellation can discard the result.
                withContext(NonCancellable) {
                    val upsertId = repository.upsertTask(taskToSave)
                    committed = true
                    obsoleteImages = previousTask?.imageNames.orEmpty() - taskToSave.imageNames.toSet()
                    val savedId = if (upsertId == -1L) requireNotNull(task.id) else upsertId
                    val reminderSynced = trySyncReminder(taskToSave.copy(id = savedId), scheduleReminder)
                    SaveTaskResult(savedId, reminderFailed = !reminderSynced, imageNames = taskToSave.imageNames)
                }
            }
        } finally {
            // Includes cancellation while waiting for the lock and deletion during import.
            // A stale draft cannot reattach obsolete names: retainedImages is checked above.
            removeImagesBestEffort(if (committed) obsoleteImages else importedImages)
        }
    }

    suspend fun setCompleted(id: Long, completed: Boolean) = mutex.withLock {
        // Read the current row rather than overwriting it with a stale list snapshot.
        val currentTask = repository.getTaskById(id) ?: return@withLock
        val updatedTask = currentTask.copy(done = completed)
        withContext(NonCancellable) {
            repository.upsertTask(updatedTask)
            syncReminder(updatedTask)
        }
    }

    suspend fun delete(id: Long) {
        var obsoleteImages = emptyList<String>()
        try {
            mutex.withLock {
                val task = repository.getTaskById(id) ?: return@withLock
                withContext(NonCancellable) {
                    // Persist first: receivers reject deleted rows even if cancelling an alarm fails.
                    repository.deleteTask(id)
                    obsoleteImages = task.imageNames
                    scheduler.cancelReminder(id)
                    if (scheduler.requiresFullSynchronization) synchronizeAll()
                }
            }
        } finally {
            removeImagesBestEffort(obsoleteImages)
        }
    }

    private suspend fun removeImagesBestEffort(names: List<String>) {
        if (names.isEmpty()) return
        withContext(NonCancellable) {
            runCatching { imageStore?.removeImages(names) }
        }
    }

    /** Rebuild schedules after reboot, permission grant or foreground entry. */
    suspend fun restoreReminders() = mutex.withLock { synchronizeAll() }

    /** Android alarm delivery checks current persistence under the same mutation lock. */
    suspend fun deliverReminder(id: Long, expectedAt: Long, notify: (Task) -> Unit) = mutex.withLock {
        val task = repository.getTaskById(id) ?: return@withLock
        val reminder = task.asReminder() ?: return@withLock
        if (reminder.repeatRule == RepeatRule.MONTHLY && !supportsMonthlyReminders) return@withLock
        // Cancellation cannot retract a receiver already waiting for this lock. Reject an old
        // firing after an edit moves the reminder to another time, even though its task still exists.
        if (task.done || reminder.nextOccurrence(expectedAt - 1) != expectedAt) return@withLock
        // Only a persisted current schedule may re-arm itself.
        try {
            scheduler.scheduleReminder(reminder)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (notificationsEnabled()) notify(task)
            throw failure
        }
        if (notificationsEnabled()) notify(task)
    }

    /** Preference changes cannot race with task edits or reminder delivery. */
    suspend fun updateNotificationPreference(persist: suspend () -> Unit) = mutex.withLock {
        // Finish applying a persisted preference even if the settings screen closes.
        withContext(NonCancellable) {
            persist()
            scheduler.refreshNotificationPreference { activeReminders() }
        }
    }

    /** A task may be saved successfully even when its OS reminder update fails. */
    private suspend fun trySyncReminder(task: Task, scheduleReminder: Boolean): Boolean {
        return try {
            if (scheduleReminder) syncReminder(task)
            else scheduler.cancelReminder(requireNotNull(task.id))
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun syncReminder(task: Task) {
        scheduler.cancelReminder(requireNotNull(task.id))
        if (scheduler.requiresFullSynchronization) {
            synchronizeAll()
        } else if (!task.done && (task.repeatRule != RepeatRule.MONTHLY || supportsMonthlyReminders)) {
            task.asReminder()?.let { scheduler.scheduleReminder(it) }
        }
    }

    private suspend fun activeReminders() =
        repository.getAllTasks().first().filter { !it.done }.mapNotNull { it.asReminder() }
            .filter { it.repeatRule != RepeatRule.MONTHLY || supportsMonthlyReminders }

    private suspend fun synchronizeAll() {
        scheduler.synchronize(activeReminders())
    }
}

class ExpiredReminderException : IllegalArgumentException("Reminder time has passed")
