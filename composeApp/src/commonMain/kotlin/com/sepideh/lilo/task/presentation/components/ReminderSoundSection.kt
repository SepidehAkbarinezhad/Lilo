package com.sepideh.lilo.task.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sepideh.lilo.core.presentation.TextType
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.AppText
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.core.presentation.components.LiloSelectionChip
import com.sepideh.lilo.task.domain.model.ReminderSoundType
import com.sepideh.lilo.task.presentation.model.label
import com.sepideh.lilo.ui.theme.*
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReminderSoundSection(
    selectedSound: ReminderSoundType, accent: Color, onSoundChange: (ReminderSoundType) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(text = Res.string.reminder_sound_label, textType = TextType.SectionTitle)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LiloSpacing.Small)) {
            ReminderSoundType.entries.forEach { sound ->
                LiloSelectionChip(stringResource(sound.label), selectedSound == sound, accent,
                    { onSoundChange(sound) }, modifier = Modifier.weight(1f), centerLabel = true)
            }
        }
    }
}

@AppPreviews
@Composable
private fun ReminderSoundSectionPreview() {
    LiloPreviewWrapper { ReminderSoundSection(ReminderSoundType.SHORT, LiloExtendedTheme.colors.tasks.accent, {}) }
}
