package com.sepideh.lilo.password.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.sepideh.lilo.password.data.PasswordWrappingKeyId
import com.sepideh.lilo.password.data.local.entity.PasswordEntity
import kotlinx.coroutines.flow.Flow

data class PasswordMetadata(
    val id: String, val title: String, val username: String, val website: String,
    val createdAt: Long, val updatedAt: Long, val serviceId: String?,
)

private const val ACTIVE_WRITER = """
    EXISTS(SELECT 1 FROM password_wrapping_keys WHERE activeSlot = 1 AND wrappingKeyId = :wrappingKeyId)
"""

// The iOS sealer still uses its fixed ID until Keychain integration.
private const val CURRENT_WRITER = """
    $ACTIVE_WRITER OR (:wrappingKeyId = '${PasswordWrappingKeyId.IOS_RSA_V1}'
        AND NOT EXISTS(SELECT 1 FROM password_wrapping_keys)
        AND NOT EXISTS(SELECT 1 FROM passwords WHERE wrappingKeyId GLOB '${PasswordWrappingKeyId.GENERATED_PREFIX}*'))
"""

@Dao
interface PasswordDao {
    @Query("SELECT COUNT(*) FROM passwords")
    fun observePasswordCount(): Flow<Int>

    @Query("SELECT id, title, username, website, createdAt, updatedAt, serviceId FROM passwords")
    fun observe(): Flow<List<PasswordMetadata>>
    @Query("SELECT * FROM passwords WHERE id = :id") suspend fun get(id: String): PasswordEntity?
    /** A failed database open/migration/query must never be treated as an unused key. */
    @Query("SELECT EXISTS(SELECT 1 FROM passwords WHERE wrappingKeyId = :wrappingKeyId)")
    suspend fun hasWrappingKeyReferences(wrappingKeyId: String): Boolean

    /** A changed/deleted snapshot is skipped; metadata and timestamps are never rewritten. */
    @Query("""
        UPDATE passwords SET wrappedKey = :wrappedKey, wrappingKeyId = :wrappingKeyId
        WHERE id = :id AND wrappingKeyId = :expectedWrappingKeyId AND wrappedKey = :expectedWrappedKey
            AND nonce = :expectedNonce AND ciphertext = :expectedCiphertext
            AND format = :expectedFormat AND updatedAt = :expectedUpdatedAt AND ($ACTIVE_WRITER)
    """)
    suspend fun updateWrappingKey(
        id: String,
        expectedWrappingKeyId: String,
        expectedWrappedKey: ByteArray,
        expectedNonce: ByteArray,
        expectedCiphertext: ByteArray,
        expectedFormat: Int,
        expectedUpdatedAt: Long,
        wrappedKey: ByteArray,
        wrappingKeyId: String,
    ): Int

    @Upsert suspend fun save(record: PasswordEntity)
    @Query("SELECT COUNT(*) FROM password_services WHERE id = :id") suspend fun serviceExists(id: String): Int
    @Transaction suspend fun saveWithService(record: PasswordEntity) {
        require(record.serviceId != null && serviceExists(record.serviceId) == 1)
        save(record)
    }
    @Query("SELECT wrappingKeyId FROM password_wrapping_keys WHERE activeSlot = 1")
    suspend fun activeWrappingKeyId(): String?

    @Query("SELECT $CURRENT_WRITER")
    suspend fun isCurrentWriter(wrappingKeyId: String): Boolean

    /** A rotation after sealing discards the envelope before any password data is written. */
    @Transaction suspend fun saveNewIfCurrent(record: PasswordEntity): Boolean {
        if (!isCurrentWriter(record.wrappingKeyId)) return false
        saveWithService(record)
        return true
    }

    @Query("DELETE FROM passwords WHERE id = :id") suspend fun delete(id: String)
}
