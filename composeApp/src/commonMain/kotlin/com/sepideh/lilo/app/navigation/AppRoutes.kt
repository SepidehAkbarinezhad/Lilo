package com.sepideh.lilo.app.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed class AppRoutes {

    @Serializable
    data object SplashScreen : AppRoutes()

    @Serializable
    data object Home : AppRoutes()

    @Serializable
    data object Settings : AppRoutes()

    @Serializable
    data object BackupRestore : AppRoutes()


    @Serializable
    sealed class Tasks : AppRoutes() {
        @Serializable
        data object List : AppRoutes()
        @Serializable
        data class Detail(val taskId : Long?) : AppRoutes()
    }


    @Serializable
    sealed class Notes : AppRoutes() {
        @Serializable
        data object List : AppRoutes()
        @Serializable
        data class Detail(val noteId : Long?) : AppRoutes()
        @Serializable
        data class View(val noteId: Long) : AppRoutes()
    }




    @Serializable
    sealed class Passwords : AppRoutes() {
        @Serializable data object List : AppRoutes()
        @Serializable data class Detail(val passwordId: String?) : AppRoutes()
    }
}
