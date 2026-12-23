package com.sepideh.lilo.backup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sepideh.lilo.app.navigation.AppRoutes
import com.sepideh.lilo.backup.domain.model.BackupSection
import com.sepideh.lilo.backup.presentation.components.BackupRestoreExpandableCard
import com.sepideh.lilo.backup.presentation.components.BackupSelectionContent
import com.sepideh.lilo.core.presentation.BaseHeader
import com.sepideh.lilo.core.presentation.BaseRoot
import com.sepideh.lilo.core.presentation.BaseScreen
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.ui.theme.LiloSpacing
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

internal enum class BackupCard { Create, Restore }

@Composable
fun BackupRestoreScreenRoot(
    viewModel: BackupSelectionViewModel,
    onNavigateTo: (AppRoutes) -> Unit,
    onBack: () -> Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BaseRoot(viewModel = viewModel, navigateTo = onNavigateTo, onBack = onBack, bodyContainer = {
        BackupRestoreScreen(state = state, onAction = viewModel::onAction, onBack = onBack)
    })
}

@Composable
internal fun BackupRestoreScreen(
    state: BackupSelectionState,
    onAction: (BackupSelectionAction) -> Unit,
    onBack: () -> Boolean,
    initialExpandedCard: BackupCard? = null,
) {
    var expandedCard by remember { mutableStateOf(initialExpandedCard) }
    BaseScreen(
        header = {
            BaseHeader(title = Res.string.backup_restore_title, onBackPressed = onBack)
        },
    ) {
        Column(
            modifier = Modifier.fillMaxSize().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LiloSpacing.Screen, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BackupRestoreExpandableCard(
                title = stringResource(Res.string.backup_create_title),
                description = stringResource(Res.string.backup_create_description),
                icon = vectorResource(Res.drawable.lilo_backup_create),
                expanded = expandedCard == BackupCard.Create,
                onToggle = { expandedCard = BackupCard.Create.takeUnless { it == expandedCard } },
            ) {
                // Only Passwords is available in the initial release.
                BackupSelectionContent(
                    state = state.copy(sections = state.sections.filterKeys { it == BackupSection.Passwords }),
                    onAction = onAction,
                )
            }
            BackupRestoreExpandableCard(
                title = stringResource(Res.string.backup_restore_card_title),
                description = stringResource(Res.string.backup_restore_description),
                icon = vectorResource(Res.drawable.lilo_backup_restore_file),
                expanded = expandedCard == BackupCard.Restore,
                onToggle = { expandedCard = BackupCard.Restore.takeUnless { it == expandedCard } },
            )
        }
    }
}

@AppPreviews
@Composable
private fun BackupRestorePreview() {
    LiloPreviewWrapper { BackupRestoreScreen(state = BackupSelectionState(), onAction = {}, onBack = { true }) }
}

@AppPreviews
@Composable
private fun CreateBackupExpandedPreview() {
    LiloPreviewWrapper {
        BackupRestoreScreen(state = previewSelection(), onAction = {}, onBack = { true },
            initialExpandedCard = BackupCard.Create)
    }
}

@AppPreviews
@Composable
private fun RestoreBackupExpandedPreview() {
    LiloPreviewWrapper {
        BackupRestoreScreen(state = BackupSelectionState(), onAction = {}, onBack = { true },
            initialExpandedCard = BackupCard.Restore)
    }
}

@androidx.compose.ui.tooling.preview.Preview(widthDp = 320, heightDp = 480, fontScale = 1.6f, locale = "fa")
@Composable
private fun LargeTextBackupRestorePreview() {
    LiloPreviewWrapper {
        BackupRestoreScreen(state = previewSelection(), onAction = {}, onBack = { true },
            initialExpandedCard = BackupCard.Create)
    }
}

// Sample counts are restricted to previews; production receives repository-backed ViewModel state.
private fun previewSelection() = BackupSelectionState(mapOf(
    BackupSection.Tasks to BackupSectionState(RecordCountState.Ready(12), selected = true),
    BackupSection.Notes to BackupSectionState(RecordCountState.Ready(0)),
    BackupSection.Passwords to BackupSectionState(RecordCountState.Ready(3)),
))

@AppPreviews
@Composable
private fun BackupSelectionPartialFailurePreview() {
    LiloPreviewWrapper {
        BackupRestoreScreen(
            state = BackupSelectionState(mapOf(
                BackupSection.Tasks to BackupSectionState(RecordCountState.Loading),
                BackupSection.Notes to BackupSectionState(RecordCountState.Failed),
                BackupSection.Passwords to BackupSectionState(RecordCountState.Ready(2), selected = true),
            )), onAction = {}, onBack = { true }, initialExpandedCard = BackupCard.Create)
    }
}

@AppPreviews
@Composable
private fun BackupSelectionEmptyPreview() {
    LiloPreviewWrapper {
        BackupRestoreScreen(
            state = BackupSelectionState(BackupSection.entries.associateWith {
                BackupSectionState(RecordCountState.Ready(0))
            }), onAction = {}, onBack = { true }, initialExpandedCard = BackupCard.Create)
    }
}
