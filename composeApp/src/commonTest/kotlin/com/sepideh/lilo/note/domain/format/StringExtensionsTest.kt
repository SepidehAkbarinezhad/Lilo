package com.sepideh.lilo.note.domain.format

import com.sepideh.lilo.core.domain.format.normalizedForTextComparison
import kotlin.test.Test
import kotlin.test.assertEquals

class StringExtensionsTest {

    @Test
    fun shouldReplaceArabicYehWithPersianYeh() {

        val input = "يادگیري"
        val expected = "یادگیری"

        val actual = input.normalizedForTextComparison()

        assertEquals(expected, actual)
    }
}