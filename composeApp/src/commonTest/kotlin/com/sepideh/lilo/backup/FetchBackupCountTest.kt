package com.sepideh.lilo.backup

import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.backup.domain.usecase.FetchBackupCount
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.task.domain.model.Task
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class FetchBackupCountTest {
    @Test fun fetchesAllSavedRecordCountsIncludingCompletedTasks() = runTest {
        val tasks = BackupTasks(Records(listOf(Task(id = 1, done = false), Task(id = 2, done = true, groupId = 8))))
        val notes = BackupNotes(Records(listOf(Note(id = 1, groupId = 7))))
        val passwords = BackupPasswords(Records(listOf(Password(id = "one"), Password(id = "two"))))
        val fetch = FetchBackupCount(tasks, notes, passwords)
        assertEquals(2, fetch(BackupSection.Tasks))
        assertEquals(1, fetch(BackupSection.Notes))
        assertEquals(2, fetch(BackupSection.Passwords))
        assertEquals(0, tasks.records.activeCollectors)
        assertEquals(0, notes.records.activeCollectors)
        assertEquals(0, passwords.records.activeCollectors)
        assertEquals(0, passwords.secretAccessAttempts)
    }

    @Test fun fetchingReturnsOneCountAndReleasesTheCollector() = runTest {
        val tasks = BackupTasks(Records(listOf(Task(id = 1))))
        val fetch = FetchBackupCount(tasks, BackupNotes(), BackupPasswords())
        val count = fetch(BackupSection.Tasks)
        tasks.records.emit(listOf(Task(id = 1, title = "Edited", done = true)))
        tasks.records.emit(emptyList())
        assertEquals(1, count)
        assertEquals(0, tasks.records.activeCollectors)
        assertEquals(1, tasks.records.subscriptions)
        assertEquals(0, fetch(BackupSection.Tasks))
    }

    @Test fun repositoryFailuresAreNotReportedAsZeroRecords() = runTest {
        val notes = BackupNotes()
        val expected = IllegalStateException("Storage unavailable")
        notes.records.fail(expected)
        val fetch = FetchBackupCount(BackupTasks(), notes, BackupPasswords())
        assertSame(expected, assertFailsWith<IllegalStateException> { fetch(BackupSection.Notes) })
    }
}
