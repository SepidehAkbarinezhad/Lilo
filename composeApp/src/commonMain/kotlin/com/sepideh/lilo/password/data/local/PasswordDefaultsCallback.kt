package com.sepideh.lilo.password.data.local

import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import com.sepideh.lilo.password.data.local.entity.PasswordServiceEntity

internal val initialServices = listOf(
    PasswordServiceEntity("apple", "Apple", "apple", true, "اپل"),
    PasswordServiceEntity("github", "GitHub", "github", true, "گیت‌هاب"),
    PasswordServiceEntity("google", "Gmail", "gmail", true, "جیمیل"),
    PasswordServiceEntity("linkedin", "LinkedIn", "linkedin", true, "لینکدین"),
    PasswordServiceEntity("instagram", "Instagram", "instagram", true, "اینستاگرام"),
    PasswordServiceEntity("mobile-banking", "Mobile banking", "mobile banking", true, "همراه بانک"),
    PasswordServiceEntity("yahoo", "Yahoo", "yahoo", true, "یاهو"),
)
fun seedPasswordServices(connection: SQLiteConnection) {
    connection.prepare("INSERT INTO password_services (id, name, nameKey, isDefault, nameFa) VALUES (?, ?, ?, 1, ?)").use { statement ->
        initialServices.forEach { service ->
            statement.bindText(1, service.id)
            statement.bindText(2, service.name)
            statement.bindText(3, service.nameKey)
            statement.bindText(4, service.nameFa)
            statement.step()
            statement.reset()
        }
    }
}
object PasswordDefaultsCallback : RoomDatabase.Callback() {
    override fun onCreate(connection: SQLiteConnection) { seedPasswordServices(connection) }
}
