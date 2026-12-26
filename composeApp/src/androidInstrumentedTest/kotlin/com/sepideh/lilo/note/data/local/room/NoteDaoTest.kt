package com.sepideh.lilo.note.data.local.room

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import kotlin.test.Test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
class NoteDaoTest {

    private lateinit var database: NoteDatabase
    private lateinit var noteDao: NoteDao

    private lateinit var noteGroupDao: NoteGroupDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        database = Room.inMemoryDatabaseBuilder(
            context,
            NoteDatabase::class.java
        ).build()

        noteDao = database.noteDao()
        noteGroupDao = database.noteGroupDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    /// UpsertWithGroup tests ///

    @Test
    fun upsertWithGroup_whenNoteIsNew_insertsNote() = runTest {
        // Arrange
        val note = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 1000L,
        )

        // Act
        val id = noteDao.upsertWithGroup(note)
        val savedNote = noteDao.getNoteById(id)

        // Assert
        assertTrue(id > 0L)
        assertEquals(note.copy(id = id), savedNote)
    }

    @Test
    fun upsertWithGroup_whenNoteExists_updatesNote() = runTest {
        // Arrange
        val note = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 1000L,
        )

        val insertedNoteId = noteDao.upsertWithGroup(note)

        val updatedNote = note.copy(
            id = insertedNoteId,
            title = "Edited Test title",
            updatedAt = 2000L
        )

        // Act
        val id = noteDao.upsertWithGroup(updatedNote)
        val savedNote = noteDao.getNoteById(id)

        // Assert
        assertEquals(insertedNoteId, id)
        assertEquals(savedNote, updatedNote)
    }


    @Test
    fun upsertWithGroup_whenGroupExists_preservesGroupId() = runTest {

        // Arrange
        val insertedGroupId =
            noteGroupDao.upsert(group = NoteGroupEntity(titleEn = "new group", titleFa = ""))

        val note = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 1000L,
            groupId = insertedGroupId
        )

        // Act
        val id = noteDao.upsertWithGroup(note)
        val savedNote = noteDao.getNoteById(id)

        // Assert
        assertTrue(id > 0L)
        assertEquals(note.copy(id = id), savedNote)
    }

    /// DeleteNote tests ///

    @Test
    fun deleteNote_whenNoteExists_removesNote() = runTest {

        val note = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 1000L,
        )

        // Act
        val id = noteDao.upsertWithGroup(note)

        noteDao.deleteNote(id)

        val savedNote = noteDao.getNoteById(id)

        assertNull(savedNote)

    }

    /// getAllNotes ///

    @Test
    fun getAllNotes_whenNotesExist_returnsNotesOrderedByUpdatedAtDescending() = runTest {

        //Arrange
        val note1 = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 2000L,
        )
        val note1Value = noteDao.upsertNote(note1).let { note1.copy(id = it) }

        val note2 = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 4000L,
            updatedAt = 5000L,
        )
        val note2Value = noteDao.upsertNote(note2).let { note2.copy(id = it) }
        val note3 = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 2000L,
            updatedAt = 6000L,
        )
        val note3Value = noteDao.upsertNote(note3).let { note3.copy(id = it) }

        //Act
        val allNote = noteDao.getAllNotes().first()

        //Assert
        assertEquals(listOf(note3Value, note2Value, note1Value), allNote)
    }


    @Test
    fun deleteGroup_whenGroupHasNotes_setsGroupIdToNull() = runTest {

        // Arrange
        val insertedGroupId =
            noteGroupDao.upsert(group = NoteGroupEntity(titleEn = "new group", titleFa = ""))

        val note = NoteEntity(
            title = "Test title",
            content = "Test content",
            createdAt = 1000L,
            updatedAt = 1000L,
            groupId = insertedGroupId
        )
        val id = noteDao.upsertWithGroup(note)

        //Act
        noteGroupDao.deleteById(insertedGroupId)

        val savedNote = noteDao.getNoteById(id)

        assertEquals(
            note.copy(id = id, groupId = null),
            savedNote
        )

    }
}
