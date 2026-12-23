package com.sepideh.lilo.password.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import com.sepideh.lilo.password.data.PasswordWrappingKeyId

@Entity(tableName = "password_wrapping_keys", indices = [Index(value = ["activeSlot"], unique = true)])
internal class PasswordWrappingKeyEntity(
    @PrimaryKey val wrappingKeyId: String,
    // Persisted WrappingKeyPolicy.code, independent of the key identity.
    val policyId: Int,
    val publicKeySha256: ByteArray,
    // SQLite permits multiple NULLs in a unique index. Only the current writer occupies slot 1.
    val activeSlot: Int?,
) {
    init {
        require(wrappingKeyId.isNotBlank())
        require(publicKeySha256.size == 32)
        require(activeSlot == null || activeSlot == 1)
    }
}

@Dao
internal abstract class PasswordWrappingKeyDao {
    @Query("SELECT * FROM password_wrapping_keys WHERE wrappingKeyId = :id")
    abstract suspend fun find(id: String): PasswordWrappingKeyEntity?

    @Query("SELECT * FROM password_wrapping_keys WHERE activeSlot = 1")
    protected abstract suspend fun selected(): PasswordWrappingKeyEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM password_wrapping_keys)")
    protected abstract suspend fun hasEntries(): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM passwords WHERE wrappingKeyId GLOB '${PasswordWrappingKeyId.GENERATED_PREFIX}*')")
    protected abstract suspend fun hasGeneratedReferences(): Boolean

    @Transaction
    open suspend fun active(): PasswordWrappingKeyEntity? {
        val key = selected()
        // If records exist but none is active, the catalog is inconsistent
        // and an exception is thrown.
        check(key != null || (!hasEntries() && !hasGeneratedReferences())) { "Wrapping key catalog has no active key" }
        return key
    }

    @Query("""
        UPDATE password_wrapping_keys SET activeSlot = NULL WHERE wrappingKeyId = :id AND activeSlot = 1
        AND (:requireUnreferenced = 0 OR NOT EXISTS(SELECT 1 FROM passwords WHERE wrappingKeyId = :id))
    """)
    protected abstract suspend fun retire(id: String, requireUnreferenced: Boolean): Int

    @Insert
    protected abstract suspend fun insert(key: PasswordWrappingKeyEntity)

    /**
     * Publish only after native verification. A stale selection loses without writing.
     * An insert conflict must escape this transaction so retirement also rolls back.
     */
    @Transaction
    open suspend fun publishIfCurrent(
        previousActiveKeyId: String?,
        candidate: PasswordWrappingKeyEntity,
        requireUnreferenced: Boolean,
    ): Boolean {
        require(candidate.activeSlot == 1)
        if (active()?.wrappingKeyId != previousActiveKeyId) return false
        // A save under the previous writer may have committed during native key generation.
        if (previousActiveKeyId != null && retire(previousActiveKeyId, requireUnreferenced) == 0) return false
        insert(candidate)
        return true
    }
}
