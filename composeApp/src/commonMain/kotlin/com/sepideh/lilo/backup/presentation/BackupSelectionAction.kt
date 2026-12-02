package com.sepideh.lilo.backup.presentation

import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.core.presentation.BaseAction

sealed interface BackupSelectionAction : BaseAction {
    data class ToggleSection(val section: BackupSection) : BackupSelectionAction
    data class RetryCount(val section: BackupSection) : BackupSelectionAction
}
