package com.example.authenticator.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.authenticator.data.local.entity.AccountEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AccountDao {
    @Query("SELECT * FROM accounts WHERE deletedAt IS NULL ORDER BY sortOrder ASC, createdAt ASC")
    abstract fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE deletedAt IS NULL ORDER BY sortOrder ASC, createdAt ASC")
    abstract suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    abstract fun observeDeleted(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    abstract fun observeById(id: UUID): Flow<AccountEntity?>

    @Query("SELECT * FROM accounts WHERE id = :id")
    abstract suspend fun getById(id: UUID): AccountEntity?

    @Query("SELECT COUNT(*) FROM accounts WHERE deletedAt IS NULL")
    abstract suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM accounts")
    abstract suspend fun countAll(): Int

    @Query("UPDATE accounts SET deletedAt = :now WHERE id = :id")
    abstract suspend fun softDelete(id: UUID, now: Long)

    @Query("UPDATE accounts SET deletedAt = NULL WHERE id = :id")
    abstract suspend fun restore(id: UUID)

    @Query("DELETE FROM accounts WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    abstract suspend fun purgeDeleted(before: Long)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM accounts")
    abstract suspend fun maxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(entity: AccountEntity)

    @Update
    abstract suspend fun update(entity: AccountEntity)

    @Query("DELETE FROM accounts WHERE id = :id")
    abstract suspend fun delete(id: UUID)

    @Query("DELETE FROM accounts")
    abstract suspend fun deleteAll()

    @Query(
        """UPDATE accounts SET issuer = :issuer, accountName = :accountName, categoryId = :categoryId,
           color = :color, icon = :icon, isFavorite = :isFavorite, updatedAt = :now WHERE id = :id""",
    )
    abstract suspend fun updateMetadata(
        id: UUID,
        issuer: String,
        accountName: String,
        categoryId: UUID?,
        color: String,
        icon: String,
        isFavorite: Boolean,
        now: Long,
    )

    @Query("UPDATE accounts SET isFavorite = :favorite, updatedAt = :now WHERE id = :id")
    abstract suspend fun setFavorite(id: UUID, favorite: Boolean, now: Long)

    /** A single UPDATE statement: atomic even without the surrounding transaction. */
    @Query("UPDATE accounts SET counter = counter + 1, updatedAt = :now WHERE id = :id AND otpType = 'HOTP'")
    protected abstract suspend fun incrementCounterRow(id: UUID, now: Long): Int

    @Query("SELECT counter FROM accounts WHERE id = :id")
    protected abstract suspend fun counterOf(id: UUID): Long?

    /** Increments the HOTP counter and reads it back in one transaction. */
    @Transaction
    open suspend fun incrementCounter(id: UUID, now: Long): Long? {
        if (incrementCounterRow(id, now) == 0) return null
        return counterOf(id)
    }

    @Query("UPDATE accounts SET counter = :counter, updatedAt = :now WHERE id = :id AND otpType = 'HOTP'")
    abstract suspend fun setCounter(id: UUID, counter: Long, now: Long)

    @Query("UPDATE accounts SET sortOrder = :sortOrder WHERE id = :id")
    protected abstract suspend fun setSortOrder(id: UUID, sortOrder: Int)

    @Transaction
    open suspend fun reorder(idsInOrder: List<UUID>) {
        idsInOrder.forEachIndexed { index, id -> setSortOrder(id, index) }
    }
}
