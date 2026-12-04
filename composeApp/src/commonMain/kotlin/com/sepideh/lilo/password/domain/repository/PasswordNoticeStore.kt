package com.sepideh.lilo.password.domain.repository

interface PasswordNoticeStore {
    suspend fun isPasswordNoticeAcknowledged(): Boolean
    suspend fun acknowledgePasswordNotice()
}
