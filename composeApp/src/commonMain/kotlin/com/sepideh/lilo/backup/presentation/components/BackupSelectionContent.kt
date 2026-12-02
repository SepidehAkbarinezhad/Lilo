package com.sepideh.lilo.backup.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.backup.presentation.RecordCountState
import com.sepideh.lilo.backup.presentation.BackupSectionState
import com.sepideh.lilo.backup.presentation.BackupSelectionAction
import com.sepideh.lilo.backup.presentation.BackupSelectionState
import com.sepideh.lilo.core.domain.model.AppLanguage
import com.sepideh.lilo.core.presentation.TextType
import com.sepideh.lilo.core.presentation.components.AppText
import com.sepideh.lilo.core.presentation.components.LiloCheckbox
import com.sepideh.lilo.core.presentation.format.localizedDigits
import com.sepideh.lilo.ui.icons.PasswordCardIcon
import com.sepideh.lilo.ui.icons.TaskCardIcon
import com.sepideh.lilo.ui.theme.*
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun BackupSelectionContent(state: BackupSelectionState, onAction: (BackupSelectionAction) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LiloSpacing.Item)) {
        AppText(text = Res.string.backup_select_data, textType = TextType.Body,
            color = LiloExtendedTheme.colors.textSecondary)
        BackupSection.entries.forEach { section ->
            BackupSectionRow(
                section = section,
                state = state.sections.getValue(section),
                onToggle = { onAction(BackupSelectionAction.ToggleSection(section)) },
                onRetry = { onAction(BackupSelectionAction.RetryCount(section)) },
            )
        }
        Button(
            // This milestone only exposes eligibility; the Continue action comes later.
            onClick = {},
            enabled = state.canContinue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            AppText(text = Res.string.backup_continue, textType = TextType.Action)
        }
    }
}

@Composable
private fun BackupSectionRow(
    section: BackupSection,
    state: BackupSectionState,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
) {
    val colors = LiloExtendedTheme.colors
    val featureColors = when (section) {
        BackupSection.Tasks -> colors.tasks
        BackupSection.Notes -> colors.notes
        BackupSection.Passwords -> colors.passwords
    }
    val title = stringResource(when (section) {
        BackupSection.Tasks -> Res.string.task_feature_title
        BackupSection.Notes -> Res.string.note_feature_title
        BackupSection.Passwords -> Res.string.password_feature_title
    })
    val icon = when (section) {
        BackupSection.Tasks -> TaskCardIcon
        BackupSection.Notes -> vectorResource(Res.drawable.home_note)
        BackupSection.Passwords -> PasswordCardIcon
    }
    val countText = when (val count = state.recordCountState) {
        RecordCountState.Loading -> stringResource(Res.string.backup_count_loading)
        RecordCountState.Failed -> stringResource(Res.string.backup_count_error)
        is RecordCountState.Ready -> pluralStringResource(
            Res.plurals.backup_record_count, count.value,
            count.value.toString().localizedDigits(LocalLiloAppLanguage.current == AppLanguage.FA),
        )
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LiloSpacing.Tiny)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (state.selected) featureColors.accent.copy(alpha = .14f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, if (state.selected) featureColors.action else MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(value = state.selected, enabled = state.canSelect, role = Role.Checkbox, onValueChange = { onToggle() })
                    .heightIn(min = LiloSize.SelectionRow)
                    .padding(start = LiloSpacing.Item, end = LiloSpacing.Tiny, top = LiloSpacing.Small, bottom = LiloSpacing.Small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LiloSpacing.Small),
            ) {
                Box(
                    Modifier.size(LiloSize.IconBadge).background(featureColors.accent.copy(alpha = .14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(LiloSize.Icon),
                        tint = if (state.canSelect) featureColors.action else colors.textDisabled)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LiloSpacing.Tiny)) {
                    AppText(text = title, textType = TextType.BodyLarge,
                        color = if (state.canSelect) colors.textPrimary else colors.textDisabled)
                    AppText(text = countText, textType = TextType.Caption,
                        color = if (state.recordCountState == RecordCountState.Failed) MaterialTheme.colorScheme.error else colors.textSupporting)
                }
                LiloCheckbox(checked = state.selected, enabled = state.canSelect, label = title,
                    accent = featureColors.accent, onCheckedChange = null)
            }
        }
        if (state.recordCountState == RecordCountState.Failed) {
            TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                AppText(text = stringResource(Res.string.backup_retry_count, title), textType = TextType.Action)
            }
        }
    }
}
