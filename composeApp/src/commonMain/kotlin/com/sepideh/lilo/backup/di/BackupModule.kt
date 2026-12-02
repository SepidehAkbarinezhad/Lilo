package com.sepideh.lilo.backup.di

import com.sepideh.lilo.backup.domain.usecase.FetchBackupCount
import com.sepideh.lilo.backup.presentation.BackupSelectionViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val backupModule = module {
    factory { FetchBackupCount(get(), get(), get()) }
    viewModel { BackupSelectionViewModel(get()) }
}
