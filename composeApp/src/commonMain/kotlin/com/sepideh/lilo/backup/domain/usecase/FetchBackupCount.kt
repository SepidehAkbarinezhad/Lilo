package com.sepideh.lilo.backup.domain.usecase

import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.note.domain.repository.NoteRepository
import com.sepideh.lilo.password.domain.repository.PasswordRepository
import com.sepideh.lilo.task.domain.repository.TaskRepository
import kotlinx.coroutines.flow.first

/** Fetches the first count from the existing repository stream, then stops observing. */
class FetchBackupCount(
    private val tasks: TaskRepository,
    private val notes: NoteRepository,
    private val passwords: PasswordRepository,
) {
    suspend operator fun invoke(section: BackupSection): Int = when (section) {
        BackupSection.Tasks -> tasks.observeTaskCount()
        BackupSection.Notes -> notes.observeNoteCount()
        // Counts credentials directly, without service metadata, authentication, or decryption.
        BackupSection.Passwords -> passwords.observePasswordCount()
    }.first()
}
