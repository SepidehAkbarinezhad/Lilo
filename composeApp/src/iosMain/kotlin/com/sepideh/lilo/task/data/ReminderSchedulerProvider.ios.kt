package com.sepideh.lilo.task.data

import com.sepideh.lilo.task.domain.model.Reminder
import com.sepideh.lilo.task.domain.model.ReminderSoundType
import com.sepideh.lilo.task.presentation.reminder.TASK_NOTIFICATION_CATEGORY
import com.sepideh.lilo.task.domain.reminder.ReminderScheduler
import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.domain.reminder.nextOccurrence
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.first
import kotlinx.datetime.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Clock
import kotlin.time.Instant
import platform.Foundation.*
import platform.UserNotifications.*

class ReminderSchedulerProvider(
    private val preferences: com.sepideh.lilo.settings.domain.repo.UserPreferencesRepository,
) : ReminderScheduler {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()
    private val prefix = "task-reminder:"

    override suspend fun refreshNotificationPreference(reminders: suspend () -> List<Reminder>) {
        synchronize(if (preferences.userPreferences.first().notificationsEnabled) reminders() else emptyList())
    }

    override suspend fun scheduleReminder(reminder: Reminder) {
        // Normal mutations use the complete list to rebalance slots used by future-start repeats.
        synchronizeRequests(listOf(reminder), "$prefix${reminder.id}:")
    }

    override suspend fun cancelReminder(taskId: Long) {
        val ids = pending().map { it.identifier }.filter { it.startsWith("$prefix$taskId:") }
        center.removePendingNotificationRequestsWithIdentifiers(ids)
        val deliveredIds = delivered().map { it.request.identifier }.filter { it.startsWith("$prefix$taskId:") }
        center.removeDeliveredNotificationsWithIdentifiers(deliveredIds)
    }

    override suspend fun synchronize(reminders: List<Reminder>) = synchronizeRequests(reminders, prefix)

    private suspend fun synchronizeRequests(reminders: List<Reminder>, scope: String) {
        if (!preferences.userPreferences.first().notificationsEnabled) {
            val ids = pending().map { it.identifier }.filter { it.startsWith(prefix) }
            center.removePendingNotificationRequestsWithIdentifiers(ids)
            return
        }
        val pending = pending()
        val otherCount = pending.count { !it.identifier.startsWith(scope) }
        val slots = (60 - otherCount).coerceAtLeast(0)
        val now = Clock.System.now().toEpochMilliseconds()
        val candidates = reminders.mapNotNull { r -> r.nextOccurrence(now)?.let { r to it } }.toMutableList()
        require(candidates.size <= slots) { "Too many scheduled reminders for iOS" }
        val firstIds = candidates.map { it.first.id }.toMutableSet()
        val requests = mutableListOf<UNNotificationRequest>()
        while (requests.size < slots && candidates.isNotEmpty()) {
            val candidate = candidates.filter { firstIds.isEmpty() || it.first.id in firstIds }.minBy { it.second }
            firstIds.remove(candidate.first.id)
            candidates.remove(candidate)
            val (reminder, at) = candidate
            val repeatTrigger = if (reminder.repeatRule != RepeatRule.NONE) repeatingTrigger(reminder) else null
            val nativeNext = repeatTrigger?.nextTriggerDate()?.timeIntervalSince1970?.times(1000)?.toLong()
            // A repeating trigger has no start-date bound. Only use it if its NEXT firing
            // matches our first allowed occurrence; otherwise queue bounded dated requests.
            val canRepeat = nativeNext != null && kotlin.math.abs(nativeNext - at) < 1000
            val trigger = if (canRepeat) repeatTrigger!! else oneShotTrigger(at, reminder.timeZoneId)
            val content = UNMutableNotificationContent().apply {
                setTitle(reminder.title); setBody(reminder.content)
                // Long is a temporary 22.4-second test asset, below the 30-second limit.
                setSound(UNNotificationSound.soundNamed(
                    when (reminder.reminderSoundType) {
                        ReminderSoundType.SHORT -> "lilo_reminder.wav"
                        ReminderSoundType.LONG -> "lilo_reminder_long.wav"
                    }
                ))
                setCategoryIdentifier(TASK_NOTIFICATION_CATEGORY)
                setUserInfo(mapOf("taskId" to reminder.id.toString()))
            }
            requests += UNNotificationRequest.requestWithIdentifier("$prefix${reminder.id}:${if (canRepeat) "repeat" else at.toString()}", content, trigger)
            if (!canRepeat) reminder.nextOccurrence(at)?.let { candidates += reminder to it }
        }
        val desired = requests.map { it.identifier }.toSet()
        center.removePendingNotificationRequestsWithIdentifiers(pending.map { it.identifier }.filter { it.startsWith(scope) && it !in desired })
        requests.forEach { add(it) }
    }

    private fun components(at: Long, zoneId: String): NSDateComponents {
        val local = Instant.fromEpochMilliseconds(at).toLocalDateTime(TimeZone.of(zoneId))
        return NSDateComponents().apply {
            calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian)
            timeZone = NSTimeZone.timeZoneWithName(zoneId)
            year = local.year.toLong(); month = local.monthNumber.toLong(); day = local.dayOfMonth.toLong()
            hour = local.hour.toLong(); minute = local.minute.toLong(); second = 0
        }
    }

    private fun oneShotTrigger(at: Long, zoneId: String) = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(components(at, zoneId), false)

    private fun repeatingTrigger(reminder: Reminder): UNCalendarNotificationTrigger {
        val local = Instant.fromEpochMilliseconds(reminder.reminderAt).toLocalDateTime(TimeZone.of(reminder.timeZoneId))
        val parts = NSDateComponents().apply {
            calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian)
            timeZone = NSTimeZone.timeZoneWithName(reminder.timeZoneId)
            hour = local.hour.toLong(); minute = local.minute.toLong(); second = 0
            if (reminder.repeatRule == RepeatRule.WEEKLY) weekday = ((local.dayOfWeek.ordinal + 1) % 7 + 1).toLong()
        }
        return UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(parts, true)
    }

    private suspend fun pending(): List<UNNotificationRequest> = suspendCancellableCoroutine { continuation ->
        center.getPendingNotificationRequestsWithCompletionHandler { requests ->
            if (continuation.isActive) continuation.resume(requests?.filterIsInstance<UNNotificationRequest>() ?: emptyList())
        }
    }

    private suspend fun delivered(): List<UNNotification> = suspendCancellableCoroutine { continuation ->
        center.getDeliveredNotificationsWithCompletionHandler { notifications ->
            if (continuation.isActive) continuation.resume(notifications?.filterIsInstance<UNNotification>() ?: emptyList())
        }
    }

    private suspend fun add(request: UNNotificationRequest): Unit = suspendCancellableCoroutine { continuation ->
        center.addNotificationRequest(request) { error ->
            if (continuation.isActive) {
                if (error == null) continuation.resume(Unit)
                else continuation.resumeWithException(IllegalStateException(error.localizedDescription))
            }
        }
    }
}
