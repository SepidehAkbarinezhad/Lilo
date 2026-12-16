package com.sepideh.lilo.note.domain.usecase

import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.note.domain.repository.NoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal class FakeNoteRepository : NoteRepository {

    var shouldFailOnSave = false

    private val notes = mutableListOf(
        Note(
            id = 1L,
            title = "خرید روزانه",
            content = "خرید شیر، نان و میوه",
            groupId = 1L,
            createdAt = 1000L,
            updatedAt = 2000L
        ),
        Note(
            id = 2L,
            title = "تمرین موسیقی",
            content = "تمرین هارمونیکا",
            groupId = 2L,
            createdAt = 3000L,
            updatedAt = 4000L,
            imageNames = listOf("music.jpg")
        ),
        Note(
            id = 3L,
            title = "مطالعه کتاب",
            content = "خواندن فصل سوم",
            groupId = null,
            createdAt = 5000L,
            updatedAt = 5000L
        ),
        Note(
            id = 4L,
            title = "یادگیری کاتلین",
            content = "تمرین تست‌نویسی",
            groupId = 1L,
            createdAt = 6000L,
            updatedAt = 7000L,
            imageNames = listOf("kotlin.jpg", "testing.jpg")
        )
    )

    private var nextId = (notes.maxOfOrNull { it.id } ?: 0L) + 1L

    override fun getAllNotes(): Flow<List<Note>> {
        return flow { emit(notes.toList()) }
    }

    override suspend fun getNoteById(id: Long): Note? {
        return notes.find { note -> note.id == id }
    }

    override suspend fun upsertNote(note: Note): Long {
        if(shouldFailOnSave) throw IllegalStateException("Database save failed")
        return when (note.id) {
            0L -> {
                notes.add(note.copy(id = nextId))
                nextId++
            }

            else -> {
                val index = notes.indexOfFirst { it.id == note.id }

                check(index != -1) { "Note not found" }

                notes[index] = note
                note.id
            }
        }
    }

    override suspend fun deleteNote(id: Long) {
        notes.removeAll { it.id == id }
    }


}

