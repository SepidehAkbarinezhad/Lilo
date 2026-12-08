package com.sepideh.lilo.task.domain.reminder

import com.sepideh.lilo.task.domain.model.MonthlyAnchor
import com.sepideh.lilo.task.domain.model.Reminder
import com.sepideh.lilo.task.domain.model.RepeatRule
import kotlin.time.Instant
import kotlinx.datetime.*

/** The original instant remains the anchor; recurrence never accumulates DST drift.
 * A nonexistent local time shifts forward through the gap. An overlap fires once,
 * at the earlier offset chosen by kotlinx-datetime.
 */
fun Reminder.nextOccurrence(afterMillis: Long): Long? =
    nextOccurrence(reminderAt, repeatRule, timeZoneId, afterMillis, monthlyAnchor)

internal fun nextOccurrence(
    reminderAt: Long, repeatRule: RepeatRule, timeZoneId: String, afterMillis: Long,
    monthlyAnchor: MonthlyAnchor? = null,
): Long? {
    if (repeatRule == RepeatRule.MONTHLY) {
        return requireNotNull(monthlyAnchor).nextOccurrence(reminderAt, TimeZone.of(timeZoneId), afterMillis)
    }
    if (reminderAt > afterMillis) return reminderAt
    if (repeatRule == RepeatRule.NONE) return null
    val zone = TimeZone.of(timeZoneId)
    val anchor = Instant.fromEpochMilliseconds(reminderAt).toLocalDateTime(zone)
    val after = Instant.fromEpochMilliseconds(afterMillis).toLocalDateTime(zone)
    val elapsedDays = anchor.date.daysUntil(after.date).coerceAtLeast(0)
    val step = repeatRule.intervalDays
    var date = anchor.date.plus((elapsedDays / step) * step, DateTimeUnit.DAY)
    while (true) {
        val candidate = LocalDateTime(date, anchor.time).toInstant(zone).toEpochMilliseconds()
        if (candidate > afterMillis && candidate >= reminderAt) return candidate
        date = date.plus(step, DateTimeUnit.DAY)
    }
}
