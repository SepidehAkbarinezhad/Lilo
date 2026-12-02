package com.sepideh.lilo.backup.presentation

import androidx.lifecycle.viewModelScope
import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.backup.domain.usecase.FetchBackupCount
import com.sepideh.lilo.core.presentation.BaseAction
import com.sepideh.lilo.core.presentation.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BackupSelectionViewModel(private val fetchCount: FetchBackupCount) : BaseViewModel() {
    private val mutableState = MutableStateFlow(BackupSelectionState())
    val state = mutableState.asStateFlow()

    init { BackupSection.entries.forEach(::fetchSectionCount) }

    override fun onAction(action: BaseAction) {
        super.onAction(action)
        when (action) {
            is BackupSelectionAction.ToggleSection -> mutableState.update { current ->
                val section = current.sections.getValue(action.section)
                if (!section.canSelect) current
                else current.copy(sections = current.sections + (action.section to section.copy(selected = !section.selected)))
            }
            is BackupSelectionAction.RetryCount -> {
                if (state.value.sections.getValue(action.section).recordCountState == RecordCountState.Failed) fetchSectionCount(action.section)
            }
        }
    }

    private fun fetchSectionCount(section: BackupSection) {
        updateCount(section, RecordCountState.Loading)
        // Fetch independently so a failed or slow section does not block the others.
        viewModelScope.launch {
            try {
                updateCount(section, RecordCountState.Ready(fetchCount(section)))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                updateCount(section, RecordCountState.Failed)
            }
        }
    }

    private fun updateCount(section: BackupSection, recordCountState: RecordCountState) {
        mutableState.update { current ->
            val updated = current.sections.getValue(section).copy(recordCountState = recordCountState)
            current.copy(sections = current.sections + (section to updated))
        }
    }

    // Selection belongs to this navigation entry; re-entering creates a fresh ViewModel.
    override fun onResetState() = Unit
}
