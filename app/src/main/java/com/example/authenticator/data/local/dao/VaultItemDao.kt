package com.example.authenticator.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.authenticator.data.local.entity.VaultItemEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
abstract class VaultItemDao {
    @Query("SELECT * FROM vault_items WHERE deletedAt IS NULL ORDER BY title COLLATE NOCASE ASC")
    abstract fun observeActive(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE deletedAt IS NULL ORDER BY title COLLATE NOCASE ASC")
    abstract suspend fun getActive(): List<VaultItemEntity>

    @Query("SELECT * FROM vault_items WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    abstract fun observeDeleted(): Flow<List<VaultItemEntity>>

    @Query("SELECT * FROM vault_items WHERE id = :id")
    abstract suspend fun getById(id: UUID): VaultItemEntity?

    @Query("SELECT COUNT(*) FROM vault_items")
    abstract suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(entity: VaultItemEntity)

    @Update
    abstract suspend fun update(entity: VaultItemEntity)

    @Query("UPDATE vault_items SET isFavorite = :favorite, updatedAt = :now WHERE id = :id")
    abstract suspend fun setFavorite(id: UUID, favorite: Boolean, now: Long)

    @Query("UPDATE vault_items SET deletedAt = :now WHERE id = :id")
    abstract suspend fun softDelete(id: UUID, now: Long)

    @Query("UPDATE vault_items SET deletedAt = NULL WHERE id = :id")
    abstract suspend fun restore(id: UUID)

    @Query("DELETE FROM vault_items WHERE id = :id")
    abstract suspend fun delete(id: UUID)

    @Query("DELETE FROM vault_items WHERE deletedAt IS NOT NULL AND deletedAt < :before")
    abstract suspend fun purgeDeleted(before: Long)

    @Query("DELETE FROM vault_items")
    abstract suspend fun deleteAll()
}
