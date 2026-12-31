package com.sepideh.lilo.backup.di

import com.sepideh.lilo.backup.data.container.BackupContainerCodec
import com.sepideh.lilo.backup.data.crypto.AndroidSodium
import com.sepideh.lilo.backup.data.crypto.BackupCrypto
import org.koin.dsl.module

internal val androidBackupModule = module {
    single { BackupCrypto(AndroidSodium) }
    single { BackupContainerCodec(get()) }
}
