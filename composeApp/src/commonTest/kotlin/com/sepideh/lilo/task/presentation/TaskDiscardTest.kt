package com.sepideh.lilo.task.presentation

import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.domain.model.MonthlyAnchor
import com.sepideh.lilo.task.domain.model.ReminderCalendarType
import com.sepideh.lilo.task.domain.model.Reminder
import com.sepideh.lilo.task.domain.model.ReminderPermission

import androidx.lifecycle.ViewModelStore
import com.sepideh.lilo.core.domain.model.*
import com.sepideh.lilo.core.domain.images.ImageSource
import com.sepideh.lilo.settings.domain.model.UserPreferences
import com.sepideh.lilo.settings.domain.repo.UserPreferencesRepository
import com.sepideh.lilo.settings.domain.usecase.*
import com.sepideh.lilo.task.domain.*
import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.task.domain.reminder.*
import com.sepideh.lilo.task.domain.repository.*
import com.sepideh.lilo.task.domain.usecase.TaskMutations
import com.sepideh.lilo.task.presentation.detail.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class TaskDiscardTest {
    private val store = ViewModelStore()
    @BeforeTest fun setUp() { Dispatchers.setMain(StandardTestDispatcher()) }
    @AfterTest fun tearDown() { store.clear(); Dispatchers.resetMain() }

    @Test fun unchangedTaskLeavesWithoutConfirmation() = runTest {
        val model = model()
        val events = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.baseOneTimeEvents.collect { events += it.navigateBack }
        }
        model.onAction(TaskDetailAction.OnGetSelectedTaskInfo(1))
        runCurrent()
        model.onAction(TaskDetailAction.Back)
        runCurrent()
        assertEquals(listOf(true), events)
        assertFalse(model.stateValue.value.confirmDiscard)
    }

    @Test fun changedTaskKeepsEditsUntilDiscardIsConfirmed() = runTest {
        val model = model()
        val events = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            model.baseOneTimeEvents.collect { events += it.navigateBack }
        }
        model.onAction(TaskDetailAction.OnGetSelectedTaskInfo(1))
        runCurrent()
        model.onAction(TaskDetailAction.OnTitleChanged("Edited"))
        model.onAction(TaskDetailAction.Back)
        runCurrent()
        assertTrue(model.stateValue.value.confirmDiscard)
        assertTrue(events.isEmpty())
        model.onAction(TaskDetailAction.KeepEditing)
        runCurrent()
        assertFalse(model.stateValue.value.confirmDiscard)
        assertEquals("Edited", model.stateValue.value.task.title)
        model.onAction(TaskDetailAction.Back)
        model.onAction(TaskDetailAction.Discard)
        runCurrent()
        assertEquals(listOf(true), events)
        assertFalse(model.stateValue.value.confirmDiscard)
    }

    @Test fun addingImagesToOtherwiseEmptyFormRequiresConfirmation() = runTest {
        val model = model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        model.onAction(TaskDetailAction.OnImagesSelected(listOf(ImageSource("photo"))))
        model.onAction(TaskDetailAction.Back)
        runCurrent()
        assertTrue(model.stateValue.value.confirmDiscard)
    }

    @Test fun unavailableTaskCannotBeSavedAsANewTask() = runTest {
        var writes = 0
        val model = model(missing = true, onSave = { writes++ })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        model.onAction(TaskDetailAction.OnGetSelectedTaskInfo(99))
        runCurrent()
        assertTrue(model.stateValue.value.loadFailed)
        assertTrue(model.stateValue.value.hasError)
        model.onAction(TaskDetailAction.OnTitleChanged("Replacement"))
        model.onAction(TaskDetailAction.OnAddTaskButton())
        runCurrent()
        assertFalse(model.stateValue.value.isSaving)
        assertEquals(0, writes)
        assertTrue(model.stateValue.value.loadFailed)
    }

    @Test fun oneTimeReminderExpiringBeforeSaveShowsFieldErrorUntilChangedOrCleared() = runTest {
        var now = 10L
        var writes = 0
        val model = model(onSave = { writes++ }, now = { now }, missingPermission = ReminderPermission.NOTIFICATIONS)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        model.onAction(TaskDetailAction.OnTitleChanged("Practice"))
        model.onAction(TaskDetailAction.OnReminderConfirmed(20, RepeatRule.NONE, "UTC"))

        now = 20
        model.onAction(TaskDetailAction.OnAddTaskButton())
        runCurrent()
        val rejected = model.stateValue.value
        assertTrue(rejected.reminderExpired)
        assertFalse(rejected.isSaving)
        assertFalse(rejected.hasError)
        assertNull(rejected.missingPermission)
        assertEquals(20L, rejected.task.reminderAt)
        assertEquals(0, writes)

        model.onAction(TaskDetailAction.OnDateReminderIcon)
        model.onAction(TaskDetailAction.OnDismissReminder)
        runCurrent()
        assertTrue(model.stateValue.value.reminderExpired)
        model.onAction(TaskDetailAction.OnReminderConfirmed(30, RepeatRule.NONE, "UTC"))
        runCurrent()
        assertFalse(model.stateValue.value.reminderExpired)
        now = 31
        model.onAction(TaskDetailAction.OnAddTaskButton())
        runCurrent()
        assertTrue(model.stateValue.value.reminderExpired)
        model.onAction(TaskDetailAction.OnClearReminder)
        runCurrent()
        assertFalse(model.stateValue.value.reminderExpired)
        model.onAction(TaskDetailAction.OnAddTaskButton())
        runCurrent()
        assertEquals(1, writes)
    }

    @Test fun titleEditKeepsHistoricalReminderWithoutRequestingPermission() = runTest {
        var writes = 0
        val model = model(onSave = { writes++ }, missingPermission = ReminderPermission.NOTIFICATIONS,
            findTask = { Task(id = it, title = "Original", reminderAt = 5, reminderTimeZoneId = "UTC") })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        model.onAction(TaskDetailAction.OnGetSelectedTaskInfo(1))
        runCurrent()
        model.onAction(TaskDetailAction.OnTitleChanged("Edited"))
        model.onAction(TaskDetailAction.OnAddTaskButton())
        runCurrent()
        assertEquals(1, writes)
        assertEquals(5L, model.stateValue.value.task.reminderAt)
        assertNull(model.stateValue.value.missingPermission)
        assertFalse(model.stateValue.value.reminderExpired)
    }

    @Test fun failedGroupReadDoesNotFreezeDraftAndRetryResubscribes() = runTest {
        var reads = 0
        val model = model(groupFlow = flow { if (reads++ == 0) error("Read failed"); emit(listOf(TaskGroup(id = 7, titleEn = "Work"))) })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        runCurrent()
        assertTrue(model.stateValue.value.hasError)
        model.onAction(TaskDetailAction.OnTitleChanged("Keep my draft"))
        runCurrent()
        assertEquals("Keep my draft", model.stateValue.value.task.title)
        model.onAction(TaskDetailAction.Retry)
        runCurrent()
        assertFalse(model.stateValue.value.hasError)
        assertTrue(model.stateValue.value.groups.any { it.id == 7L })
        assertEquals("Keep my draft", model.stateValue.value.task.title)
    }

    @Test fun failedTaskLoadCanBeRetriedWithoutLeavingTheScreen() = runTest {
        var available = false
        val model = model(findTask = { if (available) Task(id = it, title = "Recovered") else error("Read failed") })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        model.onAction(TaskDetailAction.OnGetSelectedTaskInfo(1))
        runCurrent()
        assertTrue(model.stateValue.value.loadFailed)
        available = true
        model.onAction(TaskDetailAction.Retry)
        runCurrent()
        assertFalse(model.stateValue.value.loadFailed)
        assertEquals("Recovered", model.stateValue.value.task.title)
    }

    @Test fun monthlyEditorConfirmationRetainsAnchorAndClearingRemovesIt() = runTest {
        val model = model(monthlySupported = true)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        val local = kotlinx.datetime.LocalDateTime.parse("2026-01-31T09:15")
        val anchor = MonthlyAnchor(ReminderCalendarType.JALALI, local)
        val at = kotlin.time.Instant.parse("2026-01-31T05:45:00Z").toEpochMilliseconds()
        model.onAction(TaskDetailAction.OnReminderConfirmed(at, RepeatRule.MONTHLY, "Asia/Tehran", anchor))
        model.onAction(TaskDetailAction.OnTitleChanged("Content edit"))
        model.onAction(TaskDetailAction.OnDateReminderIcon)
        model.onAction(TaskDetailAction.OnDismissReminder)
        runCurrent()
        assertTrue(model.stateValue.value.monthlyRemindersSupported)
        assertEquals(anchor, model.stateValue.value.task.monthlyAnchor)
        assertEquals("Asia/Tehran", model.stateValue.value.task.reminderTimeZoneId)
        // Switching away from Monthly must clear metadata even if an old callback carries it.
        model.onAction(TaskDetailAction.OnReminderConfirmed(at, RepeatRule.WEEKLY, "Asia/Tehran", anchor))
        runCurrent()
        assertNull(model.stateValue.value.task.monthlyAnchor)
        model.onAction(TaskDetailAction.OnReminderConfirmed(at, RepeatRule.MONTHLY, "Asia/Tehran", anchor))
        model.onAction(TaskDetailAction.OnClearReminder)
        runCurrent()
        assertNull(model.stateValue.value.task.monthlyAnchor)
        assertNull(model.stateValue.value.task.reminderAt)
    }

    @Test fun unsupportedPlatformKeepsMonthlyUnavailableInEditor() = runTest {
        val model = model()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.stateValue.collect() }
        runCurrent()
        assertFalse(model.stateValue.value.monthlyRemindersSupported)
    }

    private fun model(missing: Boolean = false, onSave: () -> Unit = { error("Discard must not save") },
        groupFlow: Flow<List<TaskGroup>> = flowOf(emptyList()),
        now: () -> Long = { 10L }, missingPermission: ReminderPermission? = null,
        findTask: ((Long) -> Task?)? = null, monthlySupported: Boolean = false): TaskDetailViewModel {
        val language = LanguageProvider(UserPreferencesManager(object : UserPreferencesRepository {
            override val userPreferences = flowOf(UserPreferences())
            override suspend fun updateTheme(theme: AppTheme) {}
            override suspend fun updateLanguage(language: AppLanguage) {}
            override suspend fun updateNotifications(enabled: Boolean) {}
        }))
        val repository = object : TaskRepository {
            override fun getAllTasks() = flowOf(emptyList<Task>())
            override fun getTasksByFilter(done: Boolean?, priority: List<Int>) = getAllTasks()
            override suspend fun clearGroup(id: Long) {}
            override suspend fun deleteTask(id: Long) {}
            override suspend fun upsertTask(task: Task): Long { onSave(); return 1 }
            override suspend fun getTaskById(id: Long) = if (findTask != null) findTask(id) else if (missing) null else Task(id = id, title = "Original", priority = 1)
        }
        val groups = object : TaskGroupRepository {
            override fun getAllGroups() = groupFlow
            override suspend fun addGroup(group: TaskGroup): Long = error("Unexpected group write")
            override suspend fun deleteGroup(id: Long) {}
            override suspend fun getGroupById(id: Long): TaskGroup? = null
        }
        val scheduler = object : ReminderScheduler {
            override val supportsMonthlyReminders = monthlySupported
            override suspend fun scheduleReminder(reminder: Reminder) {}
            override suspend fun cancelReminder(taskId: Long) {}
        }
        val permissions = object : ReminderPermissions {
            override suspend fun missingPermission(): ReminderPermission? = missingPermission
            override suspend fun request(permission: ReminderPermission) {}
        }
        return TaskDetailViewModel(TaskGroupFactory(language), language, repository, groups,
            TaskMutations(repository, scheduler, now = now), permissions).also { store.put("task", it) }
    }
}
