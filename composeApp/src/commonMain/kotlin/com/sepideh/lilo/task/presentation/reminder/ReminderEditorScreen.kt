package com.sepideh.lilo.task.presentation.reminder

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sepideh.lilo.core.presentation.SheetHeader
import com.sepideh.lilo.core.presentation.TextType
import com.sepideh.lilo.core.presentation.components.*
import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.domain.model.ReminderSoundType
import com.sepideh.lilo.task.presentation.components.*
import com.sepideh.lilo.task.domain.model.MonthlyAnchor
import com.sepideh.lilo.task.domain.model.ReminderCalendarType
import com.sepideh.lilo.core.domain.model.AppLanguage
import com.sepideh.lilo.settings.domain.usecase.LanguageProvider
import org.koin.compose.koinInject
import kotlinx.datetime.*
import kotlin.time.Clock
import kotlin.time.Instant
import lilo.composeapp.generated.resources.*
import com.sepideh.lilo.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderEditorSheet(
    reminderAt: Long?, repeatRule: RepeatRule, timeZoneId: String?, accent: Color,
    monthlyAnchor: MonthlyAnchor?, monthlySupported: Boolean, reminderSoundType: ReminderSoundType,
    onConfirm: (Long, RepeatRule, String, MonthlyAnchor?, ReminderSoundType) -> Unit, onDismiss: () -> Unit,
) {
    BaseBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxHeight(),
        contentWindowInsets = { WindowInsets.safeDrawing },
    ) {
        ReminderEditorContent(reminderAt, repeatRule, timeZoneId, accent, monthlyAnchor, monthlySupported, reminderSoundType, onConfirm, onDismiss)
    }
}

/** Editing is local; only Confirm updates the task form. Scheduling happens on Save. */
@Composable
private fun ReminderEditorContent(
    reminderAt: Long?, repeatRule: RepeatRule, timeZoneId: String?, accent: Color,
    monthlyAnchor: MonthlyAnchor?, monthlySupported: Boolean, reminderSoundType: ReminderSoundType,
    onConfirm: (Long, RepeatRule, String, MonthlyAnchor?, ReminderSoundType) -> Unit, onDismiss: () -> Unit,
) {
    val zoneId = rememberSaveable { timeZoneId ?: TimeZone.currentSystemDefault().id }
    val zone = remember(zoneId) { TimeZone.of(zoneId) }
    val languageProvider: LanguageProvider = koinInject()
    val calendarCode = rememberSaveable {
        (monthlyAnchor?.calendar ?: if (languageProvider.currentLanguage == AppLanguage.FA)
            ReminderCalendarType.JALALI else ReminderCalendarType.GREGORIAN).name
    }
    val initial = remember { monthlyAnchor?.localDateTime ?: Instant.fromEpochMilliseconds(reminderAt ?: Clock.System.now().toEpochMilliseconds()).toLocalDateTime(zone) }
    var day by rememberSaveable { mutableStateOf(initial.date.toString()) }
    var hours by rememberSaveable { mutableStateOf(initial.hour) }
    var minutes by rememberSaveable { mutableStateOf(initial.minute) }
    var repeatCode by rememberSaveable { mutableStateOf(repeatRule.name) }
    var soundCode by rememberSaveable { mutableStateOf(reminderSoundType.name) }
    var error by remember { mutableStateOf(false) }
    val selectedRepeat = RepeatRule.fromCode(repeatCode)
    val selectedSound = ReminderSoundType.fromCode(soundCode)
    val date = LocalDate.parse(day)
    val hour = hours
    val minute = minutes
    val valid = hour in 0..23 && minute in 0..59
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = LiloSpacing.Screen)
        .padding(bottom = LiloSpacing.Section)) {
        SheetHeader(Res.string.reminder_label, Res.string.confirm_action, accent, valid, onDismiss = onDismiss, onConfirm = {
            if (valid) {
                val localDateTime = LocalDateTime(date, LocalTime(hour, minute))
                val at = localDateTime.toInstant(zone).toEpochMilliseconds()
                // Existing repeats can retain their original anchor. New/edited starts must be future.
                if (at <= Clock.System.now().toEpochMilliseconds() && !(at == reminderAt && selectedRepeat != RepeatRule.NONE)) error = true
                else onConfirm(at, selectedRepeat, zoneId,
                    if (selectedRepeat == RepeatRule.MONTHLY)
                        MonthlyAnchor(ReminderCalendarType.valueOf(calendarCode), localDateTime) else null,
                    selectedSound)
            }
        })
        // Reserve exactly the message's measured height, including wrapping at larger font sizes.
        AppText(text = Res.string.reminder_future_error, textType = TextType.FieldError,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.fillMaxWidth().alpha(if (error) 1f else 0f)
                .then(if (error) Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    else Modifier.clearAndSetSemantics {}))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReminderDateSection(date, accent, onDateChange = { day = it.toString(); error = false })
            ReminderTimeSection(hours, minutes, accent,
                onHourChange = { hours = it; error = false },
                onMinuteChange = { minutes = it; error = false })
            ReminderRepeatSection(selectedRepeat, date.dayOfWeek, monthlySupported, accent,
                onRepeatChange = { repeatCode = it.name; error = false })
            ReminderSoundSection(selectedSound, accent,
                onSoundChange = { soundCode = it.name })
            Spacer(Modifier.height(8.dp))
        }
    }
}

@AppPreviews
@Composable
private fun ReminderEditorPreview() {
    LiloPreviewWrapper { ReminderEditorContent(null, RepeatRule.NONE, null, LiloExtendedTheme.colors.tasks.accent, null, true, ReminderSoundType.SHORT, { _, _, _, _, _ -> }, {}) }
}

@AppPreviews
@Composable
private fun ReminderEditorSheetPreview() {
    LiloPreviewWrapper { ReminderEditorSheet(null, RepeatRule.NONE, null, LiloExtendedTheme.colors.tasks.accent, null, true, ReminderSoundType.LONG, { _, _, _, _, _ -> }, {}) }
}
