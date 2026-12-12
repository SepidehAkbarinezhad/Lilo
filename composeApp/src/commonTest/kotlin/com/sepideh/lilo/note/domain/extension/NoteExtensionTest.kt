package com.sepideh.lilo.note.domain.extension

import com.sepideh.lilo.core.domain.extension.matching
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.note.domain.model.NoteQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NoteExtensionTest {

    private val notes = listOf(
        Note(
            id = 1L,
            title = "Shopping",
            content = "Buy milk and bread",
            groupId = 1L
        ),
        Note(
            id = 2L,
            title = "Daily plan",
            content = "Go shopping",
            groupId = 2L
        ),
        Note(
            id = 3L,
            title = "Music",
            content = "Practice harmonica",
            groupId = null
        ),
        Note(
            id = 4L,
            title = "یادگیری کاتلین",
            content = "تمرین برنامه‌نویسی",
            groupId = 1L
        ),
        Note(
            id = 5L,
            title = "کتاب",
            content = "مطالعه روزانه",
            groupId = null
        )
    )

    @Test
    fun searchEmptyQueryReturnAllList() {

        val noteQuery = NoteQuery(text = "")

        val result = notes.matching(noteQuery)

        assertEquals(notes.size, result.size)
        assertEquals(notes.toSet(), result.toSet())

    }

    @Test
    fun searchShouldReturnNotesWhoseTitleContainsQuery() {

        val noteQuery = NoteQuery(text = "كت ")
        val expected = listOf(
            Note(
                id = 5L,
                title = "کتاب",
                content = "مطالعه روزانه",
                groupId = null
            )
        )

        val result = notes.matching(noteQuery)

        assertEquals(expected, result)

    }

    @Test
    fun searchShouldReturnNotesWhoseContentContainsQuery() {

        val noteQuery = NoteQuery(text = "برنامه‌نویسي")
        val expected = listOf(
            Note(
                id = 4L,
                title = "یادگیری کاتلین",
                content = "تمرین برنامه‌نویسی",
                groupId = 1L
            ),
        )

        val result = notes.matching(noteQuery)

        assertEquals(expected, result)

    }

    @Test
    fun searchShouldReturnEmptyListWhenNoNoteMatchesQuery() {

        val noteQuery = NoteQuery(text = "سلام")

        val result = notes.matching(noteQuery)

        assertTrue { result.isEmpty() }

    }


    @Test
    fun searchShouldIgnoreLetterCase() {

        val noteQuery = NoteQuery(text = "MUSI")
        val expected = listOf(
            Note(
                id = 3L,
                title = "Music",
                content = "Practice harmonica",
                groupId = null
            ),
        )

        val result = notes.matching(noteQuery)

        assertEquals(expected, result)

    }


    @Test
    fun shouldReturnOnlyNotesBelongingToSelectedGroup() {

        val noteQuery = NoteQuery(text = "", groupId = 1L)
        val expected = listOf(
            Note(
                id = 1L,
                title = "Shopping",
                content = "Buy milk and bread",
                groupId = 1L
            ),
            Note(
                id = 4L,
                title = "یادگیری کاتلین",
                content = "تمرین برنامه‌نویسی",
                groupId = 1L
            ),
        )

        val result = notes.matching(noteQuery)

        assertEquals(expected.size, result.size)
        assertEquals(expected.toSet(), result.toSet())

    }

    @Test
    fun shouldReturnOnlyUngroupedNotes() {

        val noteQuery = NoteQuery(text = "", groupId = 0L)
        val expected = listOf(
            Note(
                id = 3L,
                title = "Music",
                content = "Practice harmonica",
                groupId = null
            ),
            Note(
                id = 5L,
                title = "کتاب",
                content = "مطالعه روزانه",
                groupId = null
            )
        )

        val result = notes.matching(noteQuery)

        assertEquals(expected.size, result.size)
        assertEquals(expected.toSet(), result.toSet())

    }

    @Test
    fun shouldReturnEmptyListWhenGroupHasNoNotes() {
        val noteQuery = NoteQuery(text = "", groupId = 7L)

        val result = notes.matching(noteQuery)

        assertTrue { result.isEmpty() }
    }
}