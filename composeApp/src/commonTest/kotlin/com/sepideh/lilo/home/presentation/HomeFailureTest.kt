package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.password.domain.crypto.PasswordEncryptionFormat
import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.password.domain.repository.PasswordRepository
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.domain.crypto.SealedPassword
import com.sepideh.lilo.password.domain.crypto.UnlockResult
import com.sepideh.lilo.password.domain.crypto.VaultCrypto
import com.sepideh.lilo.password.domain.crypto.VaultSession

import androidx.lifecycle.ViewModelStore
import com.sepideh.lilo.app.navigation.AppRoutes
import kotlinx.coroutines.launch
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.password.domain.repository.PasswordNoticeStore
import com.sepideh.lilo.note.domain.repository.NoteRepository
import com.sepideh.lilo.home.presentation.model.*
import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.task.domain.repository.TaskRepository
import com.sepideh.lilo.task.domain.reminder.*
import com.sepideh.lilo.task.domain.usecase.TaskMutations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomeFailureTest {
    @Test fun countUpdatesAndFailuresUseExistingHomeStateAndRetry() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val updates = MutableStateFlow(Result.success(3))
            val notes = TestNotes(flowOf(listOf(Note(id = 1, title = "Preview"))), updates.map { it.getOrThrow() })
            val tasks = UnusedTasks()
            val model = HomeViewModel(tasks, notes, TaskMutations(tasks, UnusedScheduler()), FakePasswords(), FakeCrypto(), AcknowledgedNotice)
            store.put("home", model)
            model.onAction(HomeAction.ObserveFeature(LiloFeature.NOTES))
            runCurrent()
            assertEquals(3, (model.state.value.reportDetails[LiloFeature.NOTES] as NoteReportDetail).totalCount)
            updates.value = Result.success(5)
            runCurrent()
            val report = model.state.value.reportDetails[LiloFeature.NOTES] as NoteReportDetail
            assertEquals(5, report.totalCount)
            assertEquals("Preview", report.latestTitle)
            updates.value = Result.failure(IllegalStateException("Count failed"))
            runCurrent()
            assertEquals(setOf(LiloFeature.NOTES), model.state.value.failedFeatures)
            updates.value = Result.success(0)
            model.onAction(HomeAction.RetryFeature(LiloFeature.NOTES))
            runCurrent()
            assertTrue(model.state.value.failedFeatures.isEmpty())
            assertEquals(0, (model.state.value.reportDetails[LiloFeature.NOTES] as NoteReportDetail).totalCount)
        } finally { store.clear(); Dispatchers.resetMain() }
    }

    @Test fun failedReportCanRetryWithoutDuplicatingHealthySubscriptions() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            var attempts = 0
            val notes = TestNotes(flow {
                attempts++
                if (attempts == 1) error("Read failed")
                emit(listOf(Note(id = 1, title = "Recovered")))
                kotlinx.coroutines.awaitCancellation()
            })
            val tasks = UnusedTasks()
            val model = HomeViewModel(tasks, notes, TaskMutations(tasks, UnusedScheduler()), FakePasswords(), FakeCrypto(), AcknowledgedNotice)
            store.put("home", model)
            model.onAction(HomeAction.ObserveFeature(LiloFeature.NOTES))
            runCurrent()
            assertEquals(setOf(LiloFeature.NOTES), model.state.value.failedFeatures)
            model.onAction(HomeAction.RetryFeature(LiloFeature.NOTES))
            runCurrent()
            assertTrue(model.state.value.failedFeatures.isEmpty())
            assertEquals("Recovered", (model.state.value.reportDetails[LiloFeature.NOTES] as NoteReportDetail).latestTitle)
            model.onAction(HomeAction.ObserveFeature(LiloFeature.NOTES))
            model.onAction(HomeAction.RetryFeature(LiloFeature.NOTES))
            runCurrent()
            assertEquals(2, attempts)
        } finally { store.clear(); Dispatchers.resetMain() }
    }
    @Test fun homeAuthenticatesExactPasswordBeforeNavigatingWithoutDecrypting() = runTest {
        withPasswordModel { model, repository, crypto, routes ->
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("one")))
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("another")))
            runCurrent()
            assertEquals(1, repository.requests)
            assertEquals("one", model.state.value.passwordRequest?.id)
            assertTrue(routes.isEmpty())
            crypto.unlock("one")
            model.passwordAuthenticated(UnlockResult.SUCCESS)
            runCurrent()
            assertEquals(listOf<AppRoutes?>(AppRoutes.Passwords.Detail("one")), routes)
            assertNull(model.state.value.passwordRequest)
            model.onResetState()
            assertTrue(crypto.unlocked) // The destination still needs this authenticated key.
        }
    }

    @Test fun cancelledHomeAuthenticationStaysOnHomeAndCanRetry() = runTest {
        withPasswordModel { model, _, crypto, routes ->
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("one")))
            runCurrent()
            model.passwordAuthenticated(UnlockResult.CANCELLED)
            runCurrent()
            assertTrue(routes.isEmpty())
            assertNull(model.state.value.openingPasswordId)
            assertNull(model.state.value.passwordAuthError)
            assertFalse(crypto.unlocked)
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("one")))
            runCurrent()
            assertNotNull(model.state.value.passwordRequest)
        }
    }

    @Test fun wrongRecordSessionCannotOpenPasswordFromHome() = runTest {
        withPasswordModel { model, _, crypto, routes ->
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("one")))
            runCurrent()
            crypto.unlock("another")
            model.passwordAuthenticated(UnlockResult.SUCCESS)
            runCurrent()
            assertTrue(routes.isEmpty())
            assertEquals(UnlockResult.FAILED, model.state.value.passwordAuthError)
            assertFalse(crypto.unlocked)
        }
    }

    @Test fun deletedPasswordNeverStartsAuthenticationAndResetIgnoresLateResult() = runTest {
        withPasswordModel { model, _, crypto, routes ->
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("deleted")))
            runCurrent()
            assertTrue(model.state.value.passwordOpenFailed)
            assertNull(model.state.value.passwordRequest)
            assertNull(model.state.value.openingPasswordId)
            model.onAction(HomeAction.OpenFeature(AppRoutes.Passwords.Detail("one")))
            runCurrent()
            model.onResetState()
            model.passwordAuthenticated(UnlockResult.SUCCESS)
            runCurrent()
            assertTrue(routes.isEmpty())
            assertFalse(crypto.unlocked)
        }
    }

    private suspend fun TestScope.withPasswordModel(block: suspend (HomeViewModel, FakePasswords, FakeCrypto, MutableList<AppRoutes?>) -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val repository = FakePasswords()
            val crypto = FakeCrypto()
            val tasks = UnusedTasks()
            val model = HomeViewModel(tasks, TestNotes(emptyFlow()), TaskMutations(tasks, UnusedScheduler()), repository, crypto, AcknowledgedNotice)
            store.put("home", model)
            val routes = mutableListOf<AppRoutes?>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.baseOneTimeEvents.collect { routes += it.route } }
            block(model, repository, crypto, routes)
        } finally { store.clear(); Dispatchers.resetMain() }
    }
    private object AcknowledgedNotice : PasswordNoticeStore {
        override suspend fun isPasswordNoticeAcknowledged() = true
        override suspend fun acknowledgePasswordNotice() = error("Already acknowledged")
    }

    private class FakePasswords : PasswordRepository {
        var requests = 0
        override fun observePasswordCount(): kotlinx.coroutines.flow.Flow<Int> = error("Count not used in this fixture")
        override fun observePasswords(): Flow<List<Password>> = error("Not used")
        override suspend fun unlockRequest(id: String): PasswordUnlockRequest {
            requests++
            require(id == "one")
            return PasswordUnlockRequest(id, SealedPassword(PasswordEncryptionFormat.ANDROID_AES_GCM_RSA_OAEP, byteArrayOf(), byteArrayOf()))
        }
        override suspend fun get(id: String): Password? = error("Home must not decrypt credentials")
        override suspend fun save(password: Password): Password = error("Not used")
        override suspend fun delete(id: String): Unit = error("Not used")
    }
    private class FakeCrypto : VaultCrypto {
        override val session = MutableStateFlow(VaultSession())
        override fun lock() { session.value = VaultSession(generation + 1) }
        fun unlock(id: String) { session.value = VaultSession(generation + 1, true, id) }
        override suspend fun seal(plaintext: ByteArray, recordId: String): SealedPassword = error("Not used")
        override suspend fun seal(plaintext: ByteArray, recordId: String, wrappingKeyId: String): SealedPassword = error("Not used")
        override suspend fun open(record: SealedPassword, recordId: String): ByteArray = error("Not used")
    }
    private class TestNotes(
        private val notes: Flow<List<Note>>,
        private val counts: Flow<Int> = flowOf(1),
    ) : NoteRepository {
        override fun observeNoteCount(): Flow<Int> = counts
        override fun getAllNotes() = notes
        override suspend fun getNoteById(id: Long): Note? = error("Not used")
        override suspend fun upsertNote(note: Note): Long = error("Not used")
        override suspend fun deleteNote(id: Long): Unit = error("Not used")
    }
    private class UnusedTasks : TaskRepository {
        override fun observeTaskCount(done: Boolean?): kotlinx.coroutines.flow.Flow<Int> = error("Count not used in this fixture")
        override fun getAllTasks(): Flow<List<Task>> = error("Not used")
        override fun getTasksByFilter(done: Boolean?, priority: List<Int>): Flow<List<Task>> = error("Not used")
        override suspend fun clearGroup(id: Long): Unit = error("Not used")
        override suspend fun deleteTask(id: Long): Unit = error("Not used")
        override suspend fun upsertTask(task: Task): Long = error("Not used")
        override suspend fun getTaskById(id: Long): Task? = error("Not used")
    }
    private class UnusedScheduler : ReminderScheduler {
        override suspend fun scheduleReminder(reminder: Reminder): Unit = error("Not used")
        override suspend fun cancelReminder(taskId: Long): Unit = error("Not used")
    }
}
