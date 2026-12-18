package com.sepideh.lilo.password.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.sepideh.lilo.core.domain.validation.requireUniqueName
import com.sepideh.lilo.password.data.local.entity.PasswordServiceEntity
import kotlinx.coroutines.flow.Flow

@Dao
abstract class PasswordServiceDao {
    @Query("SELECT * FROM password_services ORDER BY nameKey") abstract fun observe(): Flow<List<PasswordServiceEntity>>
    @Query("SELECT * FROM password_services WHERE id = :id") abstract suspend fun get(id: String): PasswordServiceEntity?
    @Insert
    abstract suspend fun insert(row: PasswordServiceEntity)
    @Query("UPDATE password_services SET name = :name, nameFa = :name, nameKey = :key WHERE id = :id AND isDefault = 0")
    abstract suspend fun rename(id: String, name: String, key: String)
    @Query("SELECT COUNT(*) FROM passwords WHERE serviceId = :id") abstract suspend fun usage(id: String): Int
    @Query("UPDATE passwords SET serviceId = :replacement WHERE serviceId = :id") protected abstract suspend fun move(id: String, replacement: String)
    @Query("DELETE FROM password_services WHERE id = :id") protected abstract suspend fun remove(id: String)
    @Query("SELECT * FROM password_services")
    abstract suspend fun getServiceSnapshot(): List<PasswordServiceEntity>

    private suspend fun checkName(name: String, excludingId: String? = null) {
        val existingNames = getServiceSnapshot().filter { it.id != excludingId }.flatMap {
            listOf(it.name, it.nameFa)
        }
        requireUniqueName(name, existingNames)
    }

    @Transaction
    open suspend fun insertUnique(row: PasswordServiceEntity) {
        checkName(row.name)
        checkName(row.nameFa)
        insert(row)
    }

    @Transaction
    open suspend fun renameUnique(id: String, name: String, key: String) {
        checkName(name, excludingId = id)
        rename(id, name, key)
    }

    @Transaction
    open suspend fun delete(id: String, replacement: String?) {
        val service = requireNotNull(get(id))
        require(!service.isDefault) { "Built-in services cannot be deleted" }
        if (usage(id) > 0) {
            require(replacement != null && replacement != id && get(replacement) != null)
            move(id, replacement)
        }
        remove(id)
    }
}