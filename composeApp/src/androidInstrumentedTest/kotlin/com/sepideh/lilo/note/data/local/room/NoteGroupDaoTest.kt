package com.sepideh.lilo.note.data.local.room

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sepideh.lilo.core.domain.validation.DuplicateNameException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class NoteGroupDaoTest {

    private lateinit var database: NoteDatabase
    private lateinit var noteGroupDao: NoteGroupDao
    private lateinit var noteDao: NoteDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        database = Room.inMemoryDatabaseBuilder(
            context,
            NoteDatabase::class.java
        ).build()

        noteGroupDao = database.noteGroupDao()
        noteDao = database.noteDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    // region UpsertUnique tests

    @Test
    fun upsertUnique_whenGroupNameIsUnique_insertsGroup() = runTest {
        // Arrange
        noteGroupDao.upsert(
            NoteGroupEntity(titleEn = "Work", titleFa = "")
        )

        val group = NoteGroupEntity(
            titleEn = "Shopping",
            titleFa = ""
        )

        // Act
        val id = noteGroupDao.upsertUnique(group)
        val savedGroup = noteGroupDao.getGroupById(id)

        // Assert
        assertTrue(id > 0L)
        assertEquals(group.copy(id = id), savedGroup)
    }

    @Test
    fun upsertUnique_whenGroupNameAlreadyExists_throwsDuplicateNameException() = runTest {
        // Arrange
        noteGroupDao.upsert(
            NoteGroupEntity(titleEn = "Shopping", titleFa = "")
        )

        // Act & Assert
        assertFailsWith<DuplicateNameException> {
            noteGroupDao.upsertUnique(
                NoteGroupEntity(titleEn = "Shopping", titleFa = "")
            )
        }

        // Verify that the duplicate group was not inserted.
        assertEquals(1, noteGroupDao.getGroupSnapshot().size)
    }

    @Test
    fun upsertUnique_whenGroupNameExistsInAnotherLanguageField_throwsDuplicateNameException() = runTest {
        // Arrange
        noteGroupDao.upsert(
            NoteGroupEntity(titleEn = "Shopping", titleFa = "")
        )

        // Act & Assert
        assertFailsWith<DuplicateNameException> {
            noteGroupDao.upsertUnique(
                NoteGroupEntity(titleEn = "", titleFa = "Shopping")
            )
        }

        assertEquals(1, noteGroupDao.getGroupSnapshot().size)
    }

    @Test
    fun upsertUnique_whenGroupNameIsUnchanged_allowsUpdate() = runTest {
        // Arrange
        val group = NoteGroupEntity(
            titleEn = "Shopping",
            titleFa = ""
        )

        val id = noteGroupDao.upsert(group)
        val existingGroup = group.copy(id = id)

        // Act
        noteGroupDao.upsertUnique(existingGroup)

        // Assert
        assertEquals(existingGroup, noteGroupDao.getGroupById(id))
        assertEquals(1, noteGroupDao.getGroupSnapshot().size)
    }

    @Test
    fun upsertUnique_whenNewGroupNameIsUnique_updatesGroup() = runTest {
        // Arrange
        val group = NoteGroupEntity(
            titleEn = "Shopping",
            titleFa = ""
        )

        val id = noteGroupDao.upsert(group)

        val updatedGroup = group.copy(
            id = id,
            titleEn = "Personal"
        )

        // Act
        noteGroupDao.upsertUnique(updatedGroup)
        val savedGroup = noteGroupDao.getGroupById(id)

        // Assert
        assertEquals(updatedGroup, savedGroup)
        assertEquals(1, noteGroupDao.getGroupSnapshot().size)
    }

    @Test
    fun upsertUnique_whenNewGroupNameAlreadyExists_throwsDuplicateNameException() = runTest {
        // Arrange
        noteGroupDao.upsert(
            NoteGroupEntity(titleEn = "Work", titleFa = "")
        )

        val group = NoteGroupEntity(
            titleEn = "Shopping",
            titleFa = ""
        )

        val id = noteGroupDao.upsert(group)

        // Act & Assert
        assertFailsWith<DuplicateNameException> {
            noteGroupDao.upsertUnique(
                group.copy(id = id, titleEn = "Work")
            )
        }

        // Verify that the original group remains unchanged.
        assertEquals(
            group.copy(id = id),
            noteGroupDao.getGroupById(id)
        )
    }

    // endregion

    // region DeleteGroup tests

    @Test
    fun deleteGroup_whenGroupHasNotes_deletesGroupAndPreservesNotes() = runTest {
        // Arrange
        val groupId = noteGroupDao.upsert(
            NoteGroupEntity(titleEn = "Shopping", titleFa = "")
        )

        val note = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 1000L,
            groupId = groupId
        )

        val noteId = noteDao.upsertNote(note)

        // Act
        noteGroupDao.deleteGroup(groupId)

        // Assert
        assertNull(noteGroupDao.getGroupById(groupId))

        assertEquals(
            note.copy(id = noteId, groupId = null),
            noteDao.getNoteById(noteId)
        )
    }

    // endregion
}