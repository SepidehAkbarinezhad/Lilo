package com.sepideh.lilo.backup

import androidx.lifecycle.ViewModelStore
import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.backup.domain.usecase.FetchBackupCount
import com.sepideh.lilo.backup.presentation.*
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.task.domain.model.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class BackupSelectionViewModelTest {
    private val store = ViewModelStore()
    @BeforeTest fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }
    @AfterTest fun cleanup() { store.clear(); Dispatchers.resetMain() }

    @Test fun startsLoadingWithNothingSelectedAndRejectsSelectionUntilLoaded() = runTest {
        val model = model(tasks = BackupTasks(Records(listOf(Task(id = 1)))))
        assertTrue(model.state.value.sections.values.all { it.recordCountState == RecordCountState.Loading && !it.selected })
        model.onAction(BackupSelectionAction.ToggleSection(BackupSection.Tasks))
        assertFalse(model.state.value.canContinue)
        runCurrent()
        assertTrue(model.state.value.sections.getValue(BackupSection.Tasks).canSelect)
        assertTrue(model.state.value.sections.values.none { it.selected })
        assertFalse(model.state.value.canContinue)
    }

    @Test fun supportsMultipleSelectionsAndNeverSelectsEmptySections() = runTest {
        val model = model(
            tasks = BackupTasks(Records(listOf(Task(id = 1)))),
            passwords = BackupPasswords(Records(listOf(Password(id = "one")))),
        )
        runCurrent()
        model.toggle(BackupSection.Notes)
        assertFalse(model.state.value.canContinue)
        model.toggle(BackupSection.Tasks)
        model.toggle(BackupSection.Passwords)
        assertTrue(model.state.value.canContinue)
        assertEquals(setOf(BackupSection.Tasks, BackupSection.Passwords), model.selected())
        model.toggle(BackupSection.Tasks)
        assertTrue(model.state.value.canContinue)
        model.toggle(BackupSection.Passwords)
        assertFalse(model.state.value.canContinue)
    }

    @Test fun fetchedCountsAndSelectionsStayFixedUntilNextScreenEntry() = runTest {
        val tasks = BackupTasks(Records(listOf(Task(id = 1))))
        val model = model(tasks = tasks)
        runCurrent()
        model.toggle(BackupSection.Tasks)
        tasks.records.emit(listOf(Task(id = 1), Task(id = 2)))
        runCurrent()
        assertEquals(RecordCountState.Ready(1), model.state.value.sections.getValue(BackupSection.Tasks).recordCountState)
        tasks.records.emit(emptyList())
        runCurrent()
        assertEquals(setOf(BackupSection.Tasks), model.selected())
        assertTrue(model.state.value.canContinue)
        assertEquals(0, tasks.records.activeCollectors)

        store.clear()
        val reopened = model(tasks = tasks)
        runCurrent()
        assertEquals(RecordCountState.Ready(0), reopened.state.value.sections.getValue(BackupSection.Tasks).recordCountState)
        assertTrue(reopened.selected().isEmpty())
        assertFalse(reopened.state.value.canContinue)
    }

    @Test fun loadingAndErrorsAreIndependentAndRetryOnlyRestartsTheFailedSection() = runTest {
        val tasks = BackupTasks(Records(listOf(Task(id = 1))))
        val notes = BackupNotes(Records(initial = null))
        val passwords = BackupPasswords().apply { records.fail() }
        val model = model(tasks, notes, passwords)
        runCurrent()
        assertEquals(RecordCountState.Loading, model.state.value.sections.getValue(BackupSection.Notes).recordCountState)
        assertEquals(RecordCountState.Failed, model.state.value.sections.getValue(BackupSection.Passwords).recordCountState)
        model.toggle(BackupSection.Passwords)
        model.toggle(BackupSection.Notes)
        assertTrue(model.selected().isEmpty())
        model.toggle(BackupSection.Tasks)
        assertTrue(model.state.value.canContinue)

        passwords.records.emit(listOf(Password(id = "one")))
        repeat(2) { model.onAction(BackupSelectionAction.RetryCount(BackupSection.Passwords)) }
        assertEquals(RecordCountState.Loading, model.state.value.sections.getValue(BackupSection.Passwords).recordCountState)
        runCurrent()
        assertEquals(RecordCountState.Ready(1), model.state.value.sections.getValue(BackupSection.Passwords).recordCountState)
        assertEquals(2, passwords.records.subscriptions)
        assertEquals(1, tasks.records.subscriptions)
        assertEquals(1, notes.records.subscriptions)
        assertEquals(setOf(BackupSection.Tasks), model.selected())
        assertEquals(0, passwords.secretAccessAttempts)
        notes.records.emit(listOf(Note(id = 1)))
        runCurrent()
        assertEquals(RecordCountState.Ready(1), model.state.value.sections.getValue(BackupSection.Notes).recordCountState)
    }

    @Test fun errorsAfterSuccessfulFetchDoNotChangeSelection() = runTest {
        val notes = BackupNotes(Records(listOf(Note(id = 1))))
        val model = model(notes = notes)
        runCurrent()
        model.toggle(BackupSection.Notes)
        notes.records.fail()
        runCurrent()
        assertEquals(RecordCountState.Ready(1), model.state.value.sections.getValue(BackupSection.Notes).recordCountState)
        assertTrue(model.state.value.canContinue)
        model.onAction(BackupSelectionAction.RetryCount(BackupSection.Notes))
        runCurrent()
        assertEquals(setOf(BackupSection.Notes), model.selected())
        assertEquals(1, notes.records.subscriptions)
    }

    @Test fun retryOnAHealthySectionDoesNotFetchAgain() = runTest {
        val tasks = BackupTasks(Records(listOf(Task(id = 1))))
        val model = model(tasks = tasks)
        runCurrent()
        model.toggle(BackupSection.Tasks)
        model.onAction(BackupSelectionAction.RetryCount(BackupSection.Tasks))
        model.onResetState()
        runCurrent()
        assertEquals(1, tasks.records.subscriptions)
        assertTrue(model.state.value.canContinue)
    }

    @Test fun clearingTheViewModelCancelsPendingFetchesWithoutReportingErrors() = runTest {
        val tasks = BackupTasks(Records(initial = null))
        val notes = BackupNotes(Records(initial = null))
        val passwords = BackupPasswords(Records(initial = null))
        val model = model(tasks, notes, passwords)
        runCurrent()
        assertEquals(1, tasks.records.activeCollectors)
        assertEquals(1, notes.records.activeCollectors)
        assertEquals(1, passwords.records.activeCollectors)
        store.clear()
        runCurrent()
        assertEquals(0, tasks.records.activeCollectors)
        assertEquals(0, notes.records.activeCollectors)
        assertEquals(0, passwords.records.activeCollectors)
        assertTrue(model.state.value.sections.values.none { it.recordCountState == RecordCountState.Failed })
    }

    private fun model(
        tasks: BackupTasks = BackupTasks(),
        notes: BackupNotes = BackupNotes(),
        passwords: BackupPasswords = BackupPasswords(),
    ) = BackupSelectionViewModel(FetchBackupCount(tasks, notes, passwords)).also { store.put("backup", it) }

    private fun BackupSelectionViewModel.toggle(section: BackupSection) = onAction(BackupSelectionAction.ToggleSection(section))
    private fun BackupSelectionViewModel.selected() = state.value.sections.filterValues { it.selected }.keys
}
