package com.example.authenticator.data.repository

import androidx.room.withTransaction
import com.example.authenticator.data.local.AuthenticatorDatabase
import com.example.authenticator.data.local.dao.CategoryDao
import com.example.authenticator.data.local.entity.CategoryEntity
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.repository.CategoryRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class CategoryRepositoryImpl @Inject constructor(
    private val database: AuthenticatorDatabase,
    private val dao: CategoryDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) : CategoryRepository {

    override fun observeCategories(): Flow<List<Category>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getCategories(): List<Category> = withContext(io) { dao.getAll().map { it.toDomain() } }

    override suspend fun addCategory(name: String, color: String): UUID = withContext(io) {
        val id = UUID.randomUUID()
        database.withTransaction {
            dao.insert(CategoryEntity(id, name.trim(), color, dao.maxSortOrder() + 1))
        }
        id
    }

    override suspend fun updateCategory(category: Category) = withContext(io) {
        dao.update(CategoryEntity(category.id, category.name.trim(), category.color, category.sortOrder))
    }

    /** Accounts in the category keep existing; the foreign key sets their category to null. */
    override suspend fun deleteCategory(id: UUID) = withContext(io) { dao.delete(id) }

    override suspend fun reorder(idsInOrder: List<UUID>) = withContext(io) { dao.reorder(idsInOrder) }

    override suspend fun deleteAll() = withContext(io) { dao.deleteAll() }

    private fun CategoryEntity.toDomain() = Category(id, name, color, sortOrder)
}
