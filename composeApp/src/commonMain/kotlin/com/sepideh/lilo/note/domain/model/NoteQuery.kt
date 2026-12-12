package com.sepideh.lilo.note.domain.model

import com.sepideh.lilo.core.domain.format.alphabeticalKey
import com.sepideh.lilo.core.domain.format.normalizedForTextComparison
import com.sepideh.lilo.core.domain.model.AppLanguage

enum class NoteSort { UPDATED, TITLE }

/** null means all groups; zero means notes with no effective group. */
data class NoteQuery(val text: String = "", val groupId: Long? = null, val sort: NoteSort = NoteSort.UPDATED,
    val language: AppLanguage = AppLanguage.EN)

