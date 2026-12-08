package com.sepideh.lilo.task.domain.model

enum class ReminderSoundType {
    SHORT, LONG;

    companion object {
        fun fromCode(code: String): ReminderSoundType = entries.firstOrNull { it.name == code } ?: SHORT
    }
}
