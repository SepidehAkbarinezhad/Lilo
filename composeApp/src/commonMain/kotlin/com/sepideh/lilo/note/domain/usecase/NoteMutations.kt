package com.sepideh.lilo.note.domain.usecase

import com.sepideh.lilo.core.domain.images.ImageSource
import com.sepideh.lilo.core.domain.images.ImageStore
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.note.domain.repository.NoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

class NoteMutations(
    private val repository: NoteRepository,
    private val imageStore: ImageStore,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val mutex = Mutex()

    suspend fun save(note: Note, selectedImages: List<ImageSource>? = null): Note = mutex.withLock {
        require(note.title.isNotBlank())
        val original = if (note.id != 0L) requireNotNull(repository.getNoteById(note.id)) else null
        val timestamp = now()
        val imported = selectedImages?.let { imageStore.importImages(it) }
        val updated = note.copy(title = note.title.trim(), imageNames = note.imageNames + imported.orEmpty(),
            createdAt = original?.createdAt ?: timestamp, updatedAt = timestamp)
        // Keep the database commit and attachment ownership transfer indivisible on cancellation.
        withContext(NonCancellable) {
            val saved = try {
                val returnedId = repository.upsertNote(updated)
                updated.copy(id = returnedId)
            } catch (failure: Throwable) {
                // New files must not be orphaned when the database write fails or is cancelled.
                imported?.let { removeBestEffort(it) }
                throw failure
            }
            // After a successful save, delete old image files that are
            // no longer referenced by the updated note.
            removeBestEffort(original?.imageNames.orEmpty() - saved.imageNames.toSet())
            saved
        }
    }

    suspend fun delete(id: Long) = mutex.withLock {
        val note = repository.getNoteById(id) ?: return@withLock
        withContext(NonCancellable) {
            repository.deleteNote(id)
            removeBestEffort(note.imageNames)
        }
    }

    private suspend fun removeBestEffort(names: List<String>) {
        if (names.isEmpty()) return
        try { imageStore.removeImages(names) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Cleanup cannot undo a committed note mutation. */ }
    }
}
