package com.sepideh.lilo.task.domain.reminder

import com.sepideh.lilo.task.domain.model.ReminderPermission

interface ReminderPermissions {
    suspend fun missingPermission(): ReminderPermission?
    suspend fun request(permission: ReminderPermission)
    suspend fun hasAccess(): Boolean = missingPermission() == null
}
