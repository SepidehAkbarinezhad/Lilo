package com.sepideh.lilo.task.domain.model

data class Reminder(
    val id: Long,
    val title: String,
    val content: String,
    val reminderAt: Long,
    val repeatRule: RepeatRule,
    val timeZoneId: String,
    val monthlyAnchor: MonthlyAnchor? = null,
    val reminderSoundType: ReminderSoundType = ReminderSoundType.SHORT,
)
