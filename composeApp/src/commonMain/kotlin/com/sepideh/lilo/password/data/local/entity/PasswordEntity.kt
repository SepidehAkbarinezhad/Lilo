package com.sepideh.lilo.password.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "passwords",
    foreignKeys = [ForeignKey(
        entity = PasswordServiceEntity::class, parentColumns = ["id"], childColumns = ["serviceId"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("serviceId")],
)
data class PasswordEntity(
    @PrimaryKey val id: String,
    val format: Int,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
    @ColumnInfo(defaultValue = "X''") val wrappedKey: ByteArray = byteArrayOf(),
    @ColumnInfo(defaultValue = "''") val title: String = "",
    @ColumnInfo(defaultValue = "''") val username: String = "",
    @ColumnInfo(defaultValue = "''") val website: String = "",
    @ColumnInfo(defaultValue = "0") val createdAt: Long = 0,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    @ColumnInfo(defaultValue = "NULL") val serviceId: String? = null,
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "''") val wrappingKeyId: String = "",
)