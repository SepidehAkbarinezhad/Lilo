package com.sepideh.lilo.backup.presentation

import com.sepideh.lilo.backup.domain.model.BackupSection

sealed interface RecordCountState {
    data object Loading : RecordCountState
    data class Ready(val value: Int) : RecordCountState
    data object Failed : RecordCountState
}

data class BackupSectionState(
    val recordCountState: RecordCountState = RecordCountState.Loading,
    val selected: Boolean = false,
) {
    val canSelect: Boolean get() = recordCountState is RecordCountState.Ready && recordCountState.value > 0
}

data class BackupSelectionState(
    val sections: Map<BackupSection, BackupSectionState> = BackupSection.entries.associateWith { BackupSectionState() },
) {
    val canContinue: Boolean get() = sections.values.any { it.selected && it.canSelect }
}
