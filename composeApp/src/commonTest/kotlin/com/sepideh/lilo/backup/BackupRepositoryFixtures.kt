package com.sepideh.lilo.backup

import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.note.domain.repository.NoteRepository
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.password.domain.repository.PasswordRepository
import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.task.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

internal class Records<T>(initial: List<T>? = emptyList()) {
    private val updates = MutableSharedFlow<Result<List<T>>>(replay = 1)
    var subscriptions = 0
        private set
    var activeCollectors = 0
        private set

    init { initial?.let(::emit) }
    fun emit(records: List<T>) { check(updates.tryEmit(Result.success(records))) }
    fun fail(error: Exception = IllegalStateException("Storage unavailable")) { check(updates.tryEmit(Result.failure(error))) }
    fun observe(): Flow<List<T>> = flow {
        subscriptions++
        activeCollectors++
        try { updates.collect { emit(it.getOrThrow()) } }
        finally { activeCollectors-- }
    }
}

internal class BackupTasks(val records: Records<Task> = Records()) : TaskRepository {
    override fun observeTaskCount(done: Boolean?) = records.observe().map { it.count { task -> done == null || task.done == done } }.distinctUntilChanged()
    override fun getAllTasks(): Flow<List<Task>> = error("Backup must use COUNT, not list reads")
    override fun getTasksByFilter(done: Boolean?, priority: List<Int>): Flow<List<Task>> = error("Counts must not use filters")
    override suspend fun clearGroup(id: Long): Unit = error("Read only")
    override suspend fun deleteTask(id: Long): Unit = error("Read only")
    override suspend fun upsertTask(task: Task): Long = error("Read only")
    override suspend fun getTaskById(id: Long): Task? = error("Use the observable repository")
}

internal class BackupNotes(val records: Records<Note> = Records()) : NoteRepository {
    override fun observeNoteCount() = records.observe().map { it.size }.distinctUntilChanged()
    override fun getAllNotes(): Flow<List<Note>> = error("Backup must use COUNT, not list reads")
    override suspend fun getNoteById(id: Long): Note? = error("Use the observable repository")
    override suspend fun upsertNote(note: Note): Long = error("Read only")
    override suspend fun deleteNote(id: Long): Unit = error("Read only")
}

internal class BackupPasswords(val records: Records<Password> = Records()) : PasswordRepository {
    var secretAccessAttempts = 0
        private set
    override fun observePasswordCount() = records.observe().map { it.size }.distinctUntilChanged()
    override fun observePasswords(): Flow<List<Password>> = error("Backup must use COUNT, not list reads")
    override suspend fun unlockRequest(id: String): PasswordUnlockRequest {
        secretAccessAttempts++
        error("Counting must not authenticate")
    }
    override suspend fun get(id: String): Password? {
        secretAccessAttempts++
        error("Counting must not decrypt")
    }
    override suspend fun save(password: Password): Password = error("Read only")
    override suspend fun delete(id: String): Unit = error("Read only")
}
