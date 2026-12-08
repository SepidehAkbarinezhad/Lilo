package com.sepideh.lilo.task.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.core.presentation.components.picker.ReminderCalendar
import com.sepideh.lilo.ui.theme.*
import kotlinx.datetime.LocalDate

@Composable
internal fun ReminderDateSection(
    date: LocalDate, accent: Color, onDateChange: (LocalDate) -> Unit,
) {
    Box(Modifier.fillMaxWidth()) {
        ReminderCalendar(date, accent, onDateChange = onDateChange)
    }
}

@AppPreviews
@Composable
private fun ReminderDateSectionPreview() {
    LiloPreviewWrapper { ReminderDateSection(LocalDate(2026, 12, 5), LiloExtendedTheme.colors.tasks.accent, {}) }
}
