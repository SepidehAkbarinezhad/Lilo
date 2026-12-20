package com.sepideh.lilo.password.presentation

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.withResumed
import com.sepideh.lilo.password.domain.crypto.UnlockResult

internal suspend fun <T : Any> deliverCredentialUnlockResult(
    lifecycle: Lifecycle,
    confirmed: Boolean,
    request: T?,
    unlock: (T) -> UnlockResult,
    onResult: (UnlockResult) -> Unit,
) {
    if (!confirmed || request == null) {
        onResult(UnlockResult.CANCELLED)
        return
    }

    // Activity results can arrive before the password destination starts again.
    // Unwrap and notify together, only once it resumes. Disposal cancels this wait.
    lifecycle.withResumed {
        onResult(unlock(request))
    }
}
