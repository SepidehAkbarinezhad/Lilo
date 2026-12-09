package com.sepideh.lilo.note.domain.model

import com.sepideh.lilo.core.domain.model.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NoteGroupTest {

    @Test
    fun createShouldSetPersianTitleWhenLanguageIsFa() {
        val title = "کارهای روزانه"
        val language = AppLanguage.FA
        val expected = NoteGroup(titleFa = title)

        val result = NoteGroup.create(title, language)

        assertEquals(expected, result)
    }

    @Test
    fun createShouldSetEnglishTitleWhenLanguageIsEn() {
        val title = "daily tasks"
        val language = AppLanguage.EN
        val expected = NoteGroup(titleEn = title)

        val result = NoteGroup.create(title, language)

        assertEquals(expected, result)
    }

    @Test
    fun createShouldThrowExceptionWhenTitleIsEmpty() {
        val title = ""
        val language = AppLanguage.EN

        assertFailsWith<IllegalArgumentException> {
            NoteGroup.create(title, language)
        }
    }

    @Test
    fun createShouldThrowExceptionWhenTitleIsBlank() {
        val title = " "
        val language = AppLanguage.EN

        assertFailsWith<IllegalArgumentException> {
            NoteGroup.create(title, language)
        }
    }


    @Test
    fun createShouldTrimEnglishTitle() {
        val title = " Daily tasks "
        val language = AppLanguage.EN
        val expected = NoteGroup(titleEn = "Daily tasks")

        val result = NoteGroup.create(title, language)

        assertEquals(expected, result)

    }

    @Test
    fun createShouldTrimPersianTitle() {
        val title = " کارهای روزانه "
        val language = AppLanguage.FA
        val expected = NoteGroup(titleFa = "کارهای روزانه")

        val result = NoteGroup.create(title, language)

        assertEquals(expected, result)

    }
}