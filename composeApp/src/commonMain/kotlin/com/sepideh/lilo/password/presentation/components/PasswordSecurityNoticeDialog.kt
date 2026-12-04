package com.sepideh.lilo.password.presentation.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sepideh.lilo.core.presentation.components.AppPreviews
import com.sepideh.lilo.core.presentation.components.FeatureConfirmationContent
import com.sepideh.lilo.core.presentation.components.LiloPreviewWrapper
import com.sepideh.lilo.ui.theme.LiloExtendedTheme
import lilo.composeapp.generated.resources.Res
import lilo.composeapp.generated.resources.password_screen_lock_notice_acknowledge
import lilo.composeapp.generated.resources.password_screen_lock_notice_message
import lilo.composeapp.generated.resources.password_screen_lock_notice_title
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PasswordSecurityNoticeDialog(onAcknowledge: () -> Unit) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        PasswordSecurityNoticeContent(onAcknowledge)
    }
}

@Composable
private fun PasswordSecurityNoticeContent(onAcknowledge: () -> Unit) {
    FeatureConfirmationContent(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        accent = LiloExtendedTheme.colors.passwords.accent,
        title = stringResource(Res.string.password_screen_lock_notice_title),
        message = stringResource(Res.string.password_screen_lock_notice_message),
        confirmLabel = stringResource(Res.string.password_screen_lock_notice_acknowledge),
        onConfirm = onAcknowledge,
        cancelLabel = null,
        onDismiss = {},
    )
}

@AppPreviews
@Composable
private fun PasswordSecurityNoticePreview() {
    LiloPreviewWrapper { PasswordSecurityNoticeContent(onAcknowledge = {}) }
}
