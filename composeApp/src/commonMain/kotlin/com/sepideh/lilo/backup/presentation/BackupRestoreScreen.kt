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
import com.sepideh.lilo.backup.presentation.components.BackupRestoreExpandableCard
import com.sepideh.lilo.core.presentation.BaseHeader
import com.sepideh.lilo.core.presentation.BaseScreen
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.ui.theme.LiloSpacing
import lilo.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private enum class BackupCard { Create, Restore }

@Composable
fun BackupRestoreScreen(onBack: () -> Boolean) {
    var expandedCard by remember { mutableStateOf<BackupCard?>(null) }
    BackupRestoreContent(
        expandedCard = expandedCard,
        onToggleCard = { card -> expandedCard = card.takeUnless { it == expandedCard } },
        onBack = onBack,
    )
}

@Composable
private fun BackupRestoreContent(
    expandedCard: BackupCard?,
    onToggleCard: (BackupCard) -> Unit,
    onBack: () -> Boolean,
) {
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
                onToggle = { onToggleCard(BackupCard.Create) },
            )
            BackupRestoreExpandableCard(
                title = stringResource(Res.string.backup_restore_card_title),
                description = stringResource(Res.string.backup_restore_description),
                icon = vectorResource(Res.drawable.lilo_backup_restore_file),
                expanded = expandedCard == BackupCard.Restore,
                onToggle = { onToggleCard(BackupCard.Restore) },
            )
        }
    }
}

@AppPreviews
@Composable
private fun BackupRestorePreview() {
    LiloPreviewWrapper { BackupRestoreScreen(onBack = { true }) }
}

@AppPreviews
@Composable
private fun CreateBackupExpandedPreview() {
    LiloPreviewWrapper {
        BackupRestoreContent(expandedCard = BackupCard.Create, onToggleCard = {}, onBack = { true })
    }
}

@AppPreviews
@Composable
private fun RestoreBackupExpandedPreview() {
    LiloPreviewWrapper {
        BackupRestoreContent(expandedCard = BackupCard.Restore, onToggleCard = {}, onBack = { true })
    }
}

@androidx.compose.ui.tooling.preview.Preview(widthDp = 320, heightDp = 480, fontScale = 1.6f, locale = "fa")
@Composable
private fun LargeTextBackupRestorePreview() {
    LiloPreviewWrapper {
        BackupRestoreContent(expandedCard = BackupCard.Create, onToggleCard = {}, onBack = { true })
    }
}
