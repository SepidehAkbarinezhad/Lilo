package com.sepideh.lilo.task.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sepideh.lilo.core.presentation.TextType
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.AppText
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.core.presentation.components.LiloSelectionChip
import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.presentation.model.label
import com.sepideh.lilo.task.presentation.model.reminderLabel
import com.sepideh.lilo.ui.theme.*
import kotlinx.datetime.DayOfWeek
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReminderRepeatSection(
    selectedRepeat: RepeatRule, dayOfWeek: DayOfWeek, monthlySupported: Boolean, accent: Color, onRepeatChange: (RepeatRule) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(text = Res.string.repeat_label, textType = TextType.SectionTitle)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LiloSpacing.Small)) {
            listOf(RepeatRule.NONE, RepeatRule.DAILY).forEach { rule ->
                LiloSelectionChip(stringResource(rule.label), selectedRepeat == rule, accent,
                    { onRepeatChange(rule) }, modifier = Modifier.weight(1f), centerLabel = true)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LiloSpacing.Small)) {
            LiloSelectionChip(stringResource(RepeatRule.WEEKLY.label), selectedRepeat == RepeatRule.WEEKLY, accent,
                { onRepeatChange(RepeatRule.WEEKLY) }, modifier = Modifier.weight(1f), centerLabel = true)
            LiloSelectionChip(stringResource(RepeatRule.MONTHLY.label), selectedRepeat == RepeatRule.MONTHLY, accent,
                { onRepeatChange(RepeatRule.MONTHLY) }, modifier = Modifier.weight(1f),
                enabled = monthlySupported, centerLabel = true)
        }
        if (selectedRepeat == RepeatRule.WEEKLY) {
            AppText(text = stringResource(Res.string.repeat_every_weekday, stringResource(dayOfWeek.reminderLabel)),
                textType = TextType.Caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@AppPreviews
@Composable
private fun ReminderRepeatSectionPreview() {
    LiloPreviewWrapper { ReminderRepeatSection(RepeatRule.WEEKLY, DayOfWeek.MONDAY, true, LiloExtendedTheme.colors.tasks.accent, {}) }
}
