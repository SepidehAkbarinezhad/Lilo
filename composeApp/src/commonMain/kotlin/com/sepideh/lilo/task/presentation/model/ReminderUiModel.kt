package com.sepideh.lilo.task.presentation.model

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.sepideh.lilo.core.presentation.format.localizedDigits
import com.sepideh.lilo.task.domain.model.ReminderSoundType
import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.domain.model.Task
import io.github.faridsolgi.persiandatetime.domain.PersianMonth
import io.github.faridsolgi.persiandatetime.extensions.toPersianDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Tolerates old rows whose reminder zone is absent rather than crashing either screen. */
@OptIn(ExperimentalTime::class)
@Composable
fun taskReminderLabel(task: Task, includeRepeat: Boolean = false): String {
    val at = task.reminderAt ?: return stringResource(Res.string.not_set_label)
    val zone = task.reminderTimeZoneId?.let { runCatching { TimeZone.of(it) }.getOrNull() } ?: TimeZone.currentSystemDefault()
    val dateTime = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone)
    val persian = LocalLayoutDirection.current == LayoutDirection.Rtl
    val today = Clock.System.now().toLocalDateTime(zone).date
    val dateLabel = when (dateTime.date.toEpochDays().toLong() - today.toEpochDays().toLong()) {
        0L -> stringResource(Res.string.task_today)
        1L -> stringResource(Res.string.task_tomorrow)
        else -> if (persian) {
            val date = dateTime.toPersianDateTime()
            "${date.day} ${PersianMonth.entries[date.month].displayName}"
        } else dateTime.date.toString()
    }
    val repeat = if (includeRepeat && task.repeatRule != RepeatRule.NONE) " · ${stringResource(task.repeatRule.label)}" else ""
    val time = "${dateTime.hour.toString().padStart(2, '0')}:${dateTime.minute.toString().padStart(2, '0')}"
    val label = "$dateLabel, \u2066$time\u2069$repeat"
    return label.localizedDigits(persian)
}

val RepeatRule.label: StringResource get() = when (this) {
    RepeatRule.NONE -> Res.string.repeat_once
    RepeatRule.DAILY -> Res.string.repeat_daily
    RepeatRule.WEEKLY -> Res.string.repeat_weekly
    RepeatRule.MONTHLY -> Res.string.repeat_monthly
}

val ReminderSoundType.label: StringResource get() = when (this) {
    ReminderSoundType.SHORT -> Res.string.reminder_sound_short
    ReminderSoundType.LONG -> Res.string.reminder_sound_long
}

internal val DayOfWeek.reminderLabel: StringResource get() = when (this) {
    DayOfWeek.MONDAY -> Res.string.weekday_mon
    DayOfWeek.TUESDAY -> Res.string.weekday_tue
    DayOfWeek.WEDNESDAY -> Res.string.weekday_wed
    DayOfWeek.THURSDAY -> Res.string.weekday_thu
    DayOfWeek.FRIDAY -> Res.string.weekday_fri
    DayOfWeek.SATURDAY -> Res.string.weekday_sat
    DayOfWeek.SUNDAY -> Res.string.weekday_sun
}
