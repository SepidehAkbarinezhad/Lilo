package com.sepideh.lilo.task.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sepideh.lilo.core.presentation.TextType
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.AppText
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.core.presentation.components.picker.TimeWheelPicker
import com.sepideh.lilo.ui.theme.*
import lilo.composeapp.generated.resources.Res
import lilo.composeapp.generated.resources.reminder_time_title

@Composable
internal fun ReminderTimeSection(
    hours: Int, minutes: Int, accent: Color, onHourChange: (Int) -> Unit, onMinuteChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(text = Res.string.reminder_time_title, textType = TextType.SectionTitle)
        TimeWheelPicker(hours, minutes, accent,
            onHourChange = onHourChange,
            onMinuteChange = onMinuteChange)
    }
}

@AppPreviews
@Composable
private fun ReminderTimeSectionPreview() {
    LiloPreviewWrapper { ReminderTimeSection(9, 30, LiloExtendedTheme.colors.tasks.accent, {}, {}) }
}
