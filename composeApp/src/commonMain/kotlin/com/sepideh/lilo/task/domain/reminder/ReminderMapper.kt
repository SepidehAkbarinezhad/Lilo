package com.sepideh.lilo.task.domain.reminder

import com.sepideh.lilo.task.domain.model.Reminder
import com.sepideh.lilo.task.domain.model.Task

fun Task.asReminder(): Reminder? {
    val at = reminderAt ?: return null
    return Reminder(requireNotNull(id), title, description, at, repeatRule, requireNotNull(reminderTimeZoneId), monthlyAnchor, reminderSoundType)
}
