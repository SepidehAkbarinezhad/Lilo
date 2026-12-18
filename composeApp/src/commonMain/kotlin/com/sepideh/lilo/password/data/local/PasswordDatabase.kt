package com.sepideh.lilo.password.data.local

import androidx.room.*
import com.sepideh.lilo.password.data.local.dao.PasswordDao
import com.sepideh.lilo.password.data.local.dao.PasswordServiceDao
import com.sepideh.lilo.password.data.local.entity.PasswordEntity
import com.sepideh.lilo.password.data.local.entity.PasswordServiceEntity

@Database(
    entities = [PasswordEntity::class, PasswordServiceEntity::class, PasswordWrappingKeyEntity::class],
    version = 2,
    exportSchema = true,
)
@ConstructedBy(PasswordDbConstructor::class)
abstract class PasswordDatabase : RoomDatabase() {
    internal abstract fun wrappingKeys(): PasswordWrappingKeyDao
    abstract fun passwords(): PasswordDao
    abstract fun services(): PasswordServiceDao
}
// Room/KSP generates the actuals; the IDE inspection cannot see ungenerated targets.
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object PasswordDbConstructor : RoomDatabaseConstructor<PasswordDatabase> { override fun initialize(): PasswordDatabase }
