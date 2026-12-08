package com.sepideh.lilo.task.domain.model

data class SaveTaskResult(
    val id: Long,
    val reminderFailed: Boolean,
    val imageNames: List<String> = emptyList(),
)
