package com.sepideh.lilo.password.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "password_services", indices = [Index(value = ["nameKey"], unique = true)])
data class PasswordServiceEntity(@PrimaryKey val id: String, val name: String, val nameKey: String, val isDefault: Boolean, val nameFa: String = name)
