package com.sepideh.lilo.password.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.sepideh.lilo.password.domain.repository.PasswordNoticeStore
import kotlinx.coroutines.flow.first

internal class DataStorePasswordNoticeStore(
    private val dataStore: DataStore<Preferences>,
) : PasswordNoticeStore {
    private val acknowledgedKey = booleanPreferencesKey("password_screen_lock_notice_acknowledged")

    override suspend fun isPasswordNoticeAcknowledged(): Boolean =
        dataStore.data.first()[acknowledgedKey] ?: false

    override suspend fun acknowledgePasswordNotice() {
        dataStore.edit { it[acknowledgedKey] = true }
    }
}
