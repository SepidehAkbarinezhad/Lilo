package com.sepideh.lilo.core.di

import com.sepideh.lilo.backup.di.backupModule
import com.sepideh.lilo.task.di.taskGroupModule
import com.sepideh.lilo.home.di.homeModule
import com.sepideh.lilo.note.di.noteModule
import com.sepideh.lilo.note.di.notePlatformModule
import com.sepideh.lilo.settings.di.settingsModule
import com.sepideh.lilo.task.di.taskModule
import com.sepideh.lilo.task.di.taskPlatformModule
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration

fun initKoin(config: KoinAppDeclaration? = null) {

    startKoin {
        //sets Koin's internal logger
        logger(PlatformLogger())
        config?.invoke(this)
        modules(
            homeModule,
            backupModule,
            coreModule,
            settingsModule,
            taskGroupModule,
            corePlatformModule(),
            taskPlatformModule(),
            notePlatformModule(),
            taskModule,
            noteModule,
            com.sepideh.lilo.password.di.passwordModule,
            com.sepideh.lilo.password.di.passwordPlatformModule()
        )
    }
}

