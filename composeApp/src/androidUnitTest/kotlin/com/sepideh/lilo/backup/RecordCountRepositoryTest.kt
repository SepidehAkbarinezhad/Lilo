package com.sepideh.lilo.backup

import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.backup.domain.usecase.FetchBackupCount
import com.sepideh.lilo.note.data.local.room.NoteDao
import com.sepideh.lilo.note.data.repository.NoteRepositoryImpl
import com.sepideh.lilo.password.data.PasswordRepositoryImpl
import com.sepideh.lilo.password.data.local.dao.PasswordDao
import com.sepideh.lilo.password.domain.crypto.VaultCrypto
import com.sepideh.lilo.password.domain.repository.PasswordServiceRepository
import com.sepideh.lilo.task.data.local.room.TaskDao
import com.sepideh.lilo.task.data.repository.TaskRepoImpl
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class RecordCountRepositoryTest {
    @Test fun backupFetchesOnlyTheFirstDaoCount() = runTest {
        val values = flowOf(0, 3, 3, 1, 0)
        val tasks = TaskRepoImpl(countOnly<TaskDao>("observeTaskCount", values))
        val notes = NoteRepositoryImpl(countOnly<NoteDao>("observeNoteCount", values))
        val passwords = PasswordRepositoryImpl(
            countOnly<PasswordDao>("observePasswordCount", values),
            unused<VaultCrypto>(), unused<PasswordServiceRepository>(),
        )
        val fetch = FetchBackupCount(tasks, notes, passwords)
        for (section in BackupSection.entries) {
            assertEquals(0, fetch(section))
        }
    }

    @Test fun taskCountsForwardAllAndUnfinishedFilters() = runTest {
        val filters = mutableListOf<Boolean?>()
        val dao = proxy<TaskDao> { name, args ->
            check(name == "observeTaskCount") { "Unexpected DAO read: $name" }
            val done = args?.single() as Boolean?
            filters += done
            flowOf(if (done == null) 5 else 2)
        }
        val repository = TaskRepoImpl(dao)
        assertEquals(listOf(5), repository.observeTaskCount().toList())
        assertEquals(listOf(2), repository.observeTaskCount(done = false).toList())
        assertEquals(listOf(null, false), filters)
    }

    @Test fun countFailuresReachBackupWithoutBecomingZero() = runTest {
        val failure = IllegalStateException("Count unavailable")
        val counts = flow<Int> { throw failure }
        val fetch = FetchBackupCount(
            TaskRepoImpl(countOnly<TaskDao>("observeTaskCount", counts)),
            NoteRepositoryImpl(countOnly<NoteDao>("observeNoteCount", counts)),
            PasswordRepositoryImpl(countOnly<PasswordDao>("observePasswordCount", counts), unused(), unused()),
        )
        for (section in BackupSection.entries) {
            assertSame(failure, assertFailsWith<IllegalStateException> { fetch(section) })
        }
    }

    // Any list read, service lookup, authentication or crypto access fails these tests.
    private inline fun <reified T> countOnly(method: String, counts: Flow<Int>): T = proxy { name, _ ->
        check(name == method) { "Unexpected read: $name" }
        counts
    }

    private inline fun <reified T> unused(): T = proxy { name, _ -> error("Unexpected access: $name") }

    private inline fun <reified T> proxy(crossinline invoke: (String, Array<out Any?>?) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            invoke(method.name, args)
        } as T
}
