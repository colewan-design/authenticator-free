package com.example.authenticator.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.authenticator.data.local.entity.CategoryEntity
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    abstract fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, name ASC")
    abstract suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM categories")
    abstract suspend fun maxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(entity: CategoryEntity)

    @Update
    abstract suspend fun update(entity: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    abstract suspend fun delete(id: UUID)

    @Query("DELETE FROM categories")
    abstract suspend fun deleteAll()

    @Query("UPDATE categories SET sortOrder = :sortOrder WHERE id = :id")
    protected abstract suspend fun setSortOrder(id: UUID, sortOrder: Int)

    @Transaction
    open suspend fun reorder(idsInOrder: List<UUID>) {
        idsInOrder.forEachIndexed { index, id -> setSortOrder(id, index) }
    }
}
