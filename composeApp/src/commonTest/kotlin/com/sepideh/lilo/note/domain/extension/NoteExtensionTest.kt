package com.sepideh.lilo.note.domain.extension

import com.sepideh.lilo.core.domain.extension.matching
import com.sepideh.lilo.core.domain.model.AppLanguage
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.note.domain.model.NoteQuery
import com.sepideh.lilo.note.domain.model.NoteSort
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NoteExtensionTest {

    // ==================== Test Data ====================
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

    private val notesForSorting = listOf(
        Note(
            id = 1L,
            title = "Music",
            createdAt = 100L,
            updatedAt = 300L
        ),
        Note(
            id = 2L,
            title = "کتاب",
            createdAt = 500L,
            updatedAt = 0L
        ),
        Note(
            id = 3L,
            title = "Shopping",
            createdAt = 200L,
            updatedAt = 300L
        ),
        Note(
            id = 4L,
            title = "آموزش",
            createdAt = 100L,
            updatedAt = 400L
        ),
        Note(
            id = 5L,
            title = "Android",
            createdAt = 150L,
            updatedAt = 0L
        )
    )

    // ==================== Search Tests ====================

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

    // ==================== Sorting Tests ====================

    @Test
    fun shouldSortNotesByLastModifiedAtDescending() {

        val noteQuery = NoteQuery(sort = NoteSort.UPDATED)
        val expected = listOf(
            Note(
                id = 2L,
                title = "کتاب",
                createdAt = 500L,
                updatedAt = 0L
            ),
            Note(
                id = 4L,
                title = "آموزش",
                createdAt = 100L,
                updatedAt = 400L
            ),
            Note(
                id = 3L,
                title = "Shopping",
                createdAt = 200L,
                updatedAt = 300L
            ),
            Note(
                id = 1L,
                title = "Music",
                createdAt = 100L,
                updatedAt = 300L
            ),
            Note(
                id = 5L,
                title = "Android",
                createdAt = 150L,
                updatedAt = 0L
            )


        )


        val result = notesForSorting.matching(noteQuery)

        assertEquals(expected, result)

    }

    @Test
    fun shouldSortNotesByTitleWithPersianFirst() {

        val noteQuery = NoteQuery(sort = NoteSort.TITLE,language = AppLanguage.FA)
        val expected = listOf(
            Note(
                id = 4L,
                title = "آموزش",
                createdAt = 100L,
                updatedAt = 400L
            ),
            Note(
                id = 2L,
                title = "کتاب",
                createdAt = 500L,
                updatedAt = 0L
            ),
            Note(
                id = 5L,
                title = "Android",
                createdAt = 150L,
                updatedAt = 0L
            ),
            Note(
                id = 1L,
                title = "Music",
                createdAt = 100L,
                updatedAt = 300L
            ),
            Note(
                id = 3L,
                title = "Shopping",
                createdAt = 200L,
                updatedAt = 300L
            ),
        )


        val result = notesForSorting.matching(noteQuery)

        assertEquals(expected, result)

    }

    @Test
    fun shouldSortNotesByTitleWithEnglishFirst() {

        val noteQuery = NoteQuery(sort = NoteSort.TITLE,language = AppLanguage.EN)
        val expected = listOf(
            Note(
                id = 5L,
                title = "Android",
                createdAt = 150L,
                updatedAt = 0L
            ),
            Note(
                id = 1L,
                title = "Music",
                createdAt = 100L,
                updatedAt = 300L
            ),
            Note(
                id = 3L,
                title = "Shopping",
                createdAt = 200L,
                updatedAt = 300L
            ),
            Note(
                id = 4L,
                title = "آموزش",
                createdAt = 100L,
                updatedAt = 400L
            ),
            Note(
                id = 2L,
                title = "کتاب",
                createdAt = 500L,
                updatedAt = 0L
            ),
        )


        val result = notesForSorting.matching(noteQuery)

        assertEquals(expected, result)

    }

    // ==================== Combined Behavior Tests ====================


    @Test
    fun searchShouldReturnEmptyListWhenNoNoteMatchesInSelectedGroup() {

        val noteQuery = NoteQuery(text = "برنامه‌نویسي", groupId = 2L)
        val expected = emptyList<Note>()
        val result = notes.matching(noteQuery)

        assertEquals(expected, result)

    }
    @Test
    fun searchShouldReturnMatchingNotesInSelectedGroup() {

        val noteQuery = NoteQuery(text = "برنامه‌نویسي", groupId = 1L)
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
}