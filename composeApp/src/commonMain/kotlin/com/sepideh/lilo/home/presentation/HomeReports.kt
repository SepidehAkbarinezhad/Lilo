package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.home.presentation.model.*

internal fun taskHomeReport(tasks: List<Task>, totalCount: Int, remainingCount: Int): TaskReportDetail {
    val selected = tasks.maxWithOrNull(compareBy<Task> { it.createdAt }.thenBy { it.id ?: Long.MIN_VALUE })
    return TaskReportDetail(selected?.title, null, remainingCount, totalCount,
        selected?.id, selected?.priority, selected?.done == true, selected?.description.orEmpty())
}

internal fun noteHomeReport(notes: List<Note>, totalCount: Int): NoteReportDetail {
    val latest = notes.maxByOrNull { it.lastModifiedAt }
    return NoteReportDetail(latest?.title.orEmpty(), latest?.content.orEmpty(), totalCount, null, totalCount, latest?.lastModifiedAt, latest?.id)
}
