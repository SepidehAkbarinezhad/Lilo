package com.sepideh.lilo.task.data.local.room

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask


fun getTaskDatabaseBuilder(): RoomDatabase.Builder<TaskDatabase> {
    val dbFilePath = documentDirectory() + "/task.db"
    return Room.databaseBuilder<TaskDatabase>(
        name = dbFilePath,
    ).setDriver(BundledSQLiteDriver()).addMigrations(TASK_MIGRATION_1_2, TASK_MIGRATION_2_3).addCallback(TaskGroupDefaultsCallback)
}

@OptIn(ExperimentalForeignApi::class)
private fun documentDirectory(): String {
    val documentDirectory = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null,
    )
    return requireNotNull(documentDirectory?.path)
}