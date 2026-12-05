package com.sepideh.lilo.password.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.sepideh.lilo.password.domain.crypto.PasswordEncryptionFormat
import com.sepideh.lilo.password.data.PasswordWrappingKeyId

internal val PASSWORD_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE passwords ADD COLUMN wrappingKeyId TEXT NOT NULL DEFAULT ''")
        // Each published v1 format used exactly one wrapping key, including on upgraded devices.
        connection.execSQL("""
            UPDATE passwords SET wrappingKeyId = '${PasswordWrappingKeyId.ANDROID_RSA_V1}'
            WHERE format = ${PasswordEncryptionFormat.ANDROID_AES_GCM_RSA_OAEP}
        """.trimIndent())
        connection.execSQL("""
            UPDATE passwords SET wrappingKeyId = '${PasswordWrappingKeyId.IOS_RSA_V1}'
            WHERE format = ${PasswordEncryptionFormat.IOS_AES_CBC_HMAC_RSA_OAEP}
        """.trimIndent())
    }
}
