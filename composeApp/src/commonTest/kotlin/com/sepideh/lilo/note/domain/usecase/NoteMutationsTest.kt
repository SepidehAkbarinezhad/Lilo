package com.sepideh.lilo.note.domain.usecase

import com.sepideh.lilo.core.domain.image.FakeImageStore
import com.sepideh.lilo.core.domain.images.ImageSource
import com.sepideh.lilo.note.domain.model.Note
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import dev.mokkery.mock
import dev.mokkery.everySuspend
import dev.mokkery.verifySuspend
import dev.mokkery.matcher.any
import dev.mokkery.answering.returns
import dev.mokkery.answering.throws
import com.sepideh.lilo.note.domain.repository.NoteRepository
import com.sepideh.lilo.core.domain.images.ImageStore
import dev.mokkery.verify.VerifyMode.Companion.exhaustiveOrder
import kotlin.IllegalStateException

class NoteMutationsTest {

    private val repository = FakeNoteRepository()
    private val imageStore = FakeImageStore()
    private var currentTime = 1000L
    private val now = { currentTime }

    private val noteMutations = NoteMutations(
        repository = repository,
        imageStore = imageStore,
        now = now
    )

    @Test
    fun saveShouldCreateNewNoteSuccessfully() = runTest {
        val note = Note(
            title = " خرید آخر هفته ",
        )
        val expected = Note(
            id = 5L,
            title = "خرید آخر هفته",
            createdAt = 1000L,
            updatedAt = 1000L
        )

        val result = noteMutations.save(
            note = note,
        )
        assertEquals(expected = expected, actual = result)
        // Verify that the note was actually saved, not just returned correctly.
        assertEquals(
            expected = expected,
            actual = repository.getNoteById(expected.id)
        )
    }

    @Test
    fun saveShouldUpdateExistingNoteSuccessfully() = runTest {
        currentTime = 7000L
        val note = Note(
            id = 2L,
            title = "موسیقی",
            content = "تمرین هارمونیکا",
            groupId = 2L,
            createdAt = 0L,
            updatedAt = 4000L,
            imageNames = listOf("music.jpg")
        )

        val expected = Note(
            id = 2L,
            title = "موسیقی",
            content = "تمرین هارمونیکا",
            groupId = 2L,
            createdAt = 3000L,
            updatedAt = now(),
            imageNames = listOf("music.jpg")
        )

        val result = noteMutations.save(
            note = note,
        )
        assertEquals(expected = expected, actual = result)
        // Verify that the note was actually saved, not just returned correctly.
        assertEquals(
            expected = expected,
            actual = repository.getNoteById(expected.id)
        )
    }

    @Test
    fun saveShouldCreateNewNoteWithImagesSuccessfully() = runTest {

        val note = Note(
            title = " خرید آخر هفته ",
        )
        val newImages = listOf(ImageSource("image.jpg"))

        val expected = Note(
            id = 5L,
            title = "خرید آخر هفته",
            createdAt = now(),
            updatedAt = now(),
            imageNames = listOf("image_1.jpg")
        )

        val result = noteMutations.save(
            note = note, selectedImages = newImages
        )

        assertEquals(expected = expected, actual = result)
        // Verify that the note was actually saved, not just returned correctly.
        assertEquals(
            expected = expected,
            actual = repository.getNoteById(expected.id)
        )
    }

    @Test
    fun saveShouldEditExistingNoteWithImagesSuccessfully() = runTest {

        val imageStore = FakeImageStore(
            initialImages = listOf("kotlin.jpg", "testing.jpg")
        )

        val noteMutations = NoteMutations(
            repository = repository,
            imageStore = imageStore,
            now = now
        )

        currentTime = 7500

        // Keep kotlin.jpg and remove testing.jpg by excluding it
        // from the note's imageNames.
        val note = Note(
            id = 4L,
            title = "یادگیری کاتلین",
            content = "تست‌نویسی",
            groupId = 1L,
            createdAt = 6000L,
            updatedAt = 7000L,
            imageNames = listOf("kotlin.jpg")
        )

        // Pass newly selected images separately so they can be
        // imported and appended to the note's existing images.
        val newImages = listOf(ImageSource("java.jpg"))

        val expected = Note(
            id = 4L,
            title = "یادگیری کاتلین",
            content = "تست‌نویسی",
            groupId = 1L,
            createdAt = 6000L,
            updatedAt = now(),
            imageNames = listOf("kotlin.jpg", "java_1.jpg")
        )

        val result = noteMutations.save(
            note = note, selectedImages = newImages
        )

        assertEquals(expected = expected, actual = result)
        // Verify that the note was actually saved, not just returned correctly.
        assertEquals(
            expected = expected,
            actual = repository.getNoteById(expected.id)
        )
        // Verify that unused images are removed,
        // retained images are preserved, and new images are stored.
        assertEquals(
            expected = listOf("kotlin.jpg", "java_1.jpg"),
            actual = imageStore.getStoredImages()
        )
    }

    @Test
    fun saveShouldRejectBlankTitle() = runTest {
        val note = Note(title = "   ")

        assertFailsWith<IllegalArgumentException> {
            noteMutations.save(note = note)
        }
    }

    @Test
    fun saveShouldRejectUpdatingNotExistingNote() = runTest {
        val note = Note(
            id = 99L,
            title = "یادگیری"
        )

        assertFailsWith<IllegalArgumentException> {
            noteMutations.save(note = note)
        }
    }

    @Test
    fun saveShouldRemoveNewImagesWhenPersistenceFails() = runTest {

        repository.shouldFailOnSave = true
        val initialImages = listOf("kotlin.jpg", "testing.jpg")
        val imageStore = FakeImageStore(
            initialImages = initialImages
        )

        val noteMutations = NoteMutations(
            repository = repository,
            imageStore = imageStore,
            now = now
        )

        val note = Note(
            title = " خرید آخر هفته ",
        )
        val newImages = listOf(ImageSource("image.jpg"))


        val exception = assertFailsWith<IllegalStateException> {
            noteMutations.save(
                note = note, selectedImages = newImages
            )
        }
        // Verify that the original database error is propagated.jo
        assertEquals("Database save failed", exception.message)
        // Verify that newly imported images are removed
        // while existing images remain untouched.
        assertEquals(expected = initialImages, actual = imageStore.getStoredImages())
    }

    @Test
    fun saveShouldRemoveNewImagesWhenPersistenceFailsWithMock() = runTest {

        // Arrange
        val repository = mock<NoteRepository>()
        val imageStore = mock<ImageStore>()

        val noteMutations = NoteMutations(
            repository = repository,
            imageStore = imageStore,
            now = now
        )

        val note = Note(title = "خرید آخر هفته")
        val newImages = listOf(ImageSource("image.jpg"))
        val importedImages = listOf("image_1.jpg")
        val failure = IllegalStateException("Database save failed")

        everySuspend {
            imageStore.importImages(newImages)
        } returns importedImages

        everySuspend {
            repository.upsertNote(any())
        } throws failure

        everySuspend {
            imageStore.removeImages(any())
        } returns Unit

        // Act
        val exception = assertFailsWith<IllegalStateException> {
            noteMutations.save(
                note = note,
                selectedImages = newImages
            )
        }

        // Assert
        assertEquals(failure.message, exception.message)

        verifySuspend(exhaustiveOrder) {
            imageStore.importImages(newImages)
            repository.upsertNote(any())
            imageStore.removeImages(importedImages)
        }
    }

    @Test
    fun saveShouldReturnNoteWhenImageCleanupFailedWithMock() = runTest {

        // Arrange
        val repository = mock<NoteRepository>()
        val imageStore = mock<ImageStore>()

        currentTime = 7000L

        val noteMutations = NoteMutations(
            repository = repository,
            imageStore = imageStore,
            now = now
        )
        val original = Note(
            id = 1L,
            title = "موسیقی",
            content = "تمرین هارمونیکا",
            groupId = 1L,
            createdAt = 3000L,
            updatedAt = 4000L,
            imageNames = listOf("music.jpg")
        )

        // Simulate removing the existing image in the UI.
        val note = original.copy(
            imageNames = emptyList()
        )


        val expected = note.copy(
            updatedAt = currentTime
        )

        everySuspend {
            repository.getNoteById(1L)
        } returns original


        everySuspend {
            repository.upsertNote(expected)
        } returns 1L

        everySuspend {
            imageStore.removeImages(any())
        } throws IllegalStateException("Image cleanup failed")


        // Act
        val result = noteMutations.save(note)

        // Assert
        assertEquals(expected, result)

        verifySuspend(exhaustiveOrder) {
            repository.getNoteById(1L)
            repository.upsertNote(expected)
            imageStore.removeImages(listOf("music.jpg"))
        }
    }

    @Test
    fun deleteShouldRemoveNoteAndItsImages() = runTest {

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
        val noteMutations =
            NoteMutations(repository = repository, imageStore = imageStore, now = now)

        everySuspend {
            repository.getNoteById(original.id)
        } returns original

        everySuspend { repository.deleteNote(1L) } returns Unit
        everySuspend { imageStore.removeImages(original.imageNames) } returns Unit

        noteMutations.delete(1L)

        verifySuspend(exhaustiveOrder) {
            repository.getNoteById(1L)
            repository.deleteNote(1L)
            imageStore.removeImages(original.imageNames)
        }
    }

    @Test
    fun deleteShouldDoNothingWhenNoteNotFound() = runTest {

        val repository = mock<NoteRepository>()
        val imageStore = mock<ImageStore>()
        val noteMutations =
            NoteMutations(repository = repository, imageStore = imageStore, now = now)

        everySuspend {
            repository.getNoteById(1L)
        } returns null

       noteMutations.delete(1L)

        verifySuspend(exhaustiveOrder) {
            repository.getNoteById(1L)
        }
    }

    // Verify that database deletion failures propagate and images remain untouched.
    @Test
    fun deleteShouldPreserveImagesWhenDatabaseDeletionFails()= runTest{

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

        val failure = IllegalStateException("Delete note failed")

        everySuspend {
            repository.getNoteById(original.id)
        } returns original

        everySuspend { repository.deleteNote(1L) } throws failure

        val result = assertFailsWith<IllegalStateException> { noteMutations.delete(1L) }
        assertEquals(failure.message, result.message )

        verifySuspend(exhaustiveOrder) {
            repository.getNoteById(1L)
            repository.deleteNote(1L)
        }
    }

    // Verify that note deletion completes because removeBestEffort catches cleanup exceptions.
    @Test
    fun deleteShouldCompleteWhenImageCleanupFails()= runTest{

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

        val failure = IllegalStateException("Remove Images failed")

        everySuspend {
            repository.getNoteById(original.id)
        } returns original

        everySuspend { repository.deleteNote(1L) } returns Unit

        everySuspend { imageStore.removeImages(any()) } throws failure

        noteMutations.delete(1L)

        verifySuspend(exhaustiveOrder) {
            repository.getNoteById(1L)
            repository.deleteNote(1L)
            imageStore.removeImages(listOf("music.jpg"))
        }
    }
}

