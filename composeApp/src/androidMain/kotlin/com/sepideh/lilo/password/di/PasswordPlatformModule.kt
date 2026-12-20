package com.sepideh.lilo.password.di

import com.sepideh.lilo.password.data.local.PASSWORD_MIGRATION_1_2
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.sepideh.lilo.password.data.AndroidWrappingKeys
import com.sepideh.lilo.password.data.crypto.WrappingKeyLifecycle
import com.sepideh.lilo.password.data.AndroidVaultCrypto
import com.sepideh.lilo.password.data.passwordDirectory
import com.sepideh.lilo.password.data.local.PasswordDatabase
import com.sepideh.lilo.password.domain.crypto.VaultCrypto
import com.sepideh.lilo.password.domain.clipboard.PasswordClipboard
import com.sepideh.lilo.password.data.AndroidPasswordClipboard
import kotlinx.coroutines.Dispatchers
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

actual fun passwordPlatformModule() = module {
    single { AndroidPasswordClipboard(androidContext()) }
    single<PasswordClipboard> { get<AndroidPasswordClipboard>() }
    single { AndroidWrappingKeys(androidContext()) }
    single { WrappingKeyLifecycle(get<PasswordDatabase>().wrappingKeys(), get(), get<AndroidWrappingKeys>()) }
    single<VaultCrypto> { AndroidVaultCrypto(get(), get()) }
    single { Room.databaseBuilder<PasswordDatabase>(androidContext(), passwordDirectory(androidContext()).resolve("passwords.db").absolutePath)
        .addMigrations(PASSWORD_MIGRATION_1_2)
        .addCallback(com.sepideh.lilo.password.data.local.PasswordDefaultsCallback).setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build() }
}
