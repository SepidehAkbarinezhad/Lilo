package com.sepideh.lilo.task.domain.reminder

import com.sepideh.lilo.task.domain.model.Reminder
import kotlinx.coroutines.CancellationException

interface ReminderScheduler {
    // Opt in only when the platform implements Monthly delivery.
    val supportsMonthlyReminders: Boolean get() = false

    /** Keep whole-list reconciliation unless a platform can update reminders independently. */
    val requiresFullSynchronization: Boolean get() = true

    /** Android gates delivery; platforms with OS-delivered notifications rebuild pending requests. */
    suspend fun refreshNotificationPreference(reminders: suspend () -> List<Reminder>) = Unit

    suspend fun scheduleReminder(reminder: Reminder)
    suspend fun cancelReminder(taskId: Long)
    suspend fun synchronize(reminders: List<Reminder>) {
        var firstFailure: Exception? = null
        reminders.forEach { reminder ->
            try { scheduleReminder(reminder) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                println("Reminder scheduling failed for task ${reminder.id}: ${failure::class.simpleName}")
                if (firstFailure == null) firstFailure = failure
                else if (firstFailure !== failure) firstFailure.addSuppressed(failure)
            }
        }
        firstFailure?.let { throw it }
    }
}
