package com.sepideh.lilo.note.domain.usecase

import com.sepideh.lilo.core.domain.image.FakeImageStore
import com.sepideh.lilo.core.domain.images.ImageSource
import com.sepideh.lilo.core.domain.images.ImageStore
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.note.domain.repository.NoteRepository
import dev.mokkery.answering.returns
import dev.mokkery.answering.throws
import dev.mokkery.everySuspend
import dev.mokkery.matcher.any
import dev.mokkery.mock
import dev.mokkery.verify.VerifyMode.Companion.exhaustiveOrder
import dev.mokkery.verifySuspend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue


class NoteMutationsConcurrencyTest {

    private var currentTime = 1000L
    private val now = { currentTime }

    @Test
    fun deleteShouldPropagateCancellationExceptionWhenImageCleanupFails()= runTest{

        val original = Note(
            id = 1L,
            title = "موسیقی",
            content = "تمرین هارمونیکا",
            groupId = 2L,
            createdAt = 3000L,
            updatedAt = 4000L,
            imageNames = listOf("music.jpg")
        )

        val repository = mock<NoteRepository>()
        val imageStore = mock<ImageStore>()
        val noteMutations = NoteMutations(repository = repository, imageStore = imageStore, now = now)


        val failure = CancellationException("Remove Images canceled")

        everySuspend {
            repository.getNoteById(original.id)
        } returns original

        everySuspend { repository.deleteNote(1L) } returns Unit

        everySuspend { imageStore.removeImages(any()) } throws failure

        val result = assertFailsWith<CancellationException> { noteMutations.delete(1L) }

        assertEquals(expected = failure.message, actual = result.message)

        verifySuspend(exhaustiveOrder) {
            repository.getNoteById(1L)
            repository.deleteNote(1L)
            imageStore.removeImages(listOf("music.jpg"))
        }
    }

    @Test
    fun saveShouldFinishCommitWhenCoroutineIsCancelled() = runTest {
        val repository = FakeNoteRepository()
        val imageStore = FakeImageStore()

        val saveStarted = CompletableDeferred<Unit>()
        val allowSave = CompletableDeferred<Unit>()

        val delayedRepository = object : NoteRepository by repository {
            override suspend fun upsertNote(note: Note): Long {
                saveStarted.complete(Unit)
                allowSave.await()
                return repository.upsertNote(note)
            }
        }

        val mutations = NoteMutations(
            repository = delayedRepository,
            imageStore = imageStore,
            now = { 1000L }
        )

        val job = launch {
            mutations.save(
                note = Note(title = "خرید"),
                selectedImages = listOf(ImageSource("image.jpg"))
            )
        }

        saveStarted.await()
        job.cancel()
        allowSave.complete(Unit)
        job.join()

        val saved = repository.getNoteById(5L)

        assertTrue(job.isCancelled)
        assertNotNull(saved)
        assertEquals("خرید", saved.title)
        assertEquals(saved.imageNames, imageStore.getStoredImages())
    }

    @Test
    fun deleteShouldWaitUntilSaveFinishes() = runTest {
        val repository = FakeNoteRepository()
        val imageStore = FakeImageStore()

        val saveStarted = CompletableDeferred<Unit>()
        val allowSave = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()

        val delayedRepository = object : NoteRepository by repository {

            override suspend fun upsertNote(note: Note): Long {
                events.add("saveStarted")
                saveStarted.complete(Unit)
                allowSave.await()

                val id = repository.upsertNote(note)
                events.add("saveFinished")
                return id
            }

            override suspend fun getNoteById(id: Long): Note? {
                events.add("getNote")
                return repository.getNoteById(id)
            }

            override suspend fun deleteNote(id: Long) {
                events.add("delete")
                repository.deleteNote(id)
            }
        }

        val mutations = NoteMutations(
            repository = delayedRepository,
            imageStore = imageStore,
            now = { 1000L }
        )

        val note = repository.getNoteById(1L)!!

        val saveJob = launch {
            mutations.save(note.copy(title = "عنوان جدید"))
        }

        saveStarted.await()

        val deleteJob = launch {
            mutations.delete(note.id)
        }

        runCurrent()

        // Delete must wait for the save lock.
        assertEquals(
            listOf("getNote", "saveStarted"),
            events
        )

        allowSave.complete(Unit)

        saveJob.join()
        deleteJob.join()

        assertEquals(
            listOf(
                "getNote",
                "saveStarted",
                "saveFinished",
                "getNote",
                "delete"
            ),
            events
        )

        assertNull(repository.getNoteById(note.id))
    }
}
