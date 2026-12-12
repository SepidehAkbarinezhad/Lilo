package com.sepideh.lilo.note.domain.model

import com.sepideh.lilo.core.domain.model.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NoteGroupTest {

    private val newFaTitle = "کارهای روزانه"
    private val newEnTitle = "daily tasks"
    private val languageEn = AppLanguage.EN
    private val languageFa = AppLanguage.FA

    private val oldGroup = NoteGroup(
        id = 12L,
        titleFa = "دندان پزشکی",
        titleEn = "Dentistry",
        isDefault = false
    )

    @Test
    fun createShouldSetPersianTitleWhenLanguageIsFa() {

        val expected = NoteGroup(titleFa = newFaTitle)

        val result = NoteGroup.create(newFaTitle, languageFa)

        assertEquals(expected, result)
    }

    @Test
    fun createShouldSetEnglishTitleWhenLanguageIsEn() {

        val expected = NoteGroup(titleEn = newEnTitle)

        val result = NoteGroup.create(newEnTitle, languageEn)

        assertEquals(expected, result)
    }

    @Test
    fun createShouldThrowExceptionWhenTitleIsEmpty() {
        val title = ""

        assertFailsWith<IllegalArgumentException> {
            NoteGroup.create(title, languageEn)
        }
    }

    @Test
    fun createShouldThrowExceptionWhenTitleIsBlank() {
        val title = " "

        assertFailsWith<IllegalArgumentException> {
            NoteGroup.create(title, languageEn)
        }
    }


    @Test
    fun createShouldTrimEnglishTitle() {
        val title = " Daily tasks "
        val expected = NoteGroup(titleEn = "Daily tasks")

        val result = NoteGroup.create(title, languageEn)

        assertEquals(expected, result)
    }

    @Test
    fun createShouldTrimPersianTitle() {
        val title = " کارهای روزانه "
        val expected = NoteGroup(titleFa = "کارهای روزانه")

        val result = NoteGroup.create(title, languageFa)

        assertEquals(expected, result)
    }

    @Test
    fun renameShouldSetPersianTitleWhenLanguageIsFa() {
        val expected = oldGroup.copy(titleFa = newFaTitle)

        val result = oldGroup.renamed(newFaTitle, languageFa)

        assertEquals(expected, result)
    }


    @Test
    fun renameShouldSetEnglishTitleWhenLanguageIsEn() {
        val expected = oldGroup.copy(titleEn = newEnTitle)

        val result = oldGroup.renamed(newEnTitle, languageEn)

        assertEquals(expected, result)
    }

    @Test
    fun renameShouldThrowExceptionWhenGroupIsDefault() {
        val defaultGroup = NoteGroup(
            id = 12L,
            titleFa = "دندان پزشکی",
            titleEn = "Dentistry",
            isDefault = true
        )

        assertFailsWith<IllegalArgumentException> {
            defaultGroup.renamed(newEnTitle, languageEn)
        }

    }

    @Test
    fun renameShouldThrowExceptionWhenTitleIsEmpty() {
        val title = ""

        assertFailsWith<IllegalArgumentException> {
            oldGroup.renamed(title, languageEn)
        }
    }

    @Test
    fun renameShouldThrowExceptionWhenTitleIsBlank() {
        val title = " "

        assertFailsWith<IllegalArgumentException> {
            oldGroup.renamed(title, languageEn)
        }
    }

    @Test
    fun renameShouldTrimEnglishTitle() {
        val title = " Daily tasks "
        val expected = oldGroup.copy(titleEn = "Daily tasks")

        val result = oldGroup.renamed(title, languageEn)

        assertEquals(expected, result)

    }

    @Test
    fun renameShouldTrimPersianTitle() {
        val title = " کارهای روزانه "
        val expected = oldGroup.copy(titleFa = "کارهای روزانه")

        val result = oldGroup.renamed(title, languageFa)

        assertEquals(expected, result)

    }
}