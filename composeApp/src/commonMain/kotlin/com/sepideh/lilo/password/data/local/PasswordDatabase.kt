package com.sepideh.lilo.password.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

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

data class PasswordMetadata(
    val id: String, val title: String, val username: String, val website: String,
    val createdAt: Long, val updatedAt: Long, val serviceId: String?,
)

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
            AND format = :expectedFormat AND updatedAt = :expectedUpdatedAt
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
    @Query("DELETE FROM passwords WHERE id = :id") suspend fun delete(id: String)
}

@Database(entities = [PasswordEntity::class, PasswordServiceEntity::class], version = 2, exportSchema = true)
@ConstructedBy(PasswordDbConstructor::class)
abstract class PasswordDatabase : RoomDatabase() {
    abstract fun passwords(): PasswordDao
    abstract fun services(): PasswordServiceDao
}
// Room/KSP generates the actuals; the IDE inspection cannot see ungenerated targets.
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object PasswordDbConstructor : RoomDatabaseConstructor<PasswordDatabase> { override fun initialize(): PasswordDatabase }
