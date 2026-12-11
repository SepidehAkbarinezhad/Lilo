package com.sepideh.lilo.password.presentation.detail

import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.password.domain.validation.PasswordValidationError
import com.sepideh.lilo.password.domain.crypto.PasswordUnlockRequest
import com.sepideh.lilo.password.presentation.components.PasswordServicesState


data class PasswordDetailState(
    val isEditing: Boolean = false,
    val services: PasswordServicesState = PasswordServicesState(),
    val locked: Boolean = true,
    val record: Password = Password(),
    val request: PasswordUnlockRequest? = null,
    val loadFailed: Boolean = false, val loading: Boolean = false, val saving: Boolean = false,
    val error: Boolean = false, val setupRequired: Boolean = false,
    val validationErrors: Set<PasswordValidationError> = emptySet(),
    val visible: Boolean = false, val discardOpen: Boolean = false,
)
