package com.example.authenticator.data.repository

import com.example.authenticator.core.utils.Clock
import com.example.authenticator.data.local.dao.VaultItemDao
import com.example.authenticator.data.local.entity.VaultItemEntity
import com.example.authenticator.data.vault.VaultItemCodec
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.domain.model.VaultItem
import com.example.authenticator.domain.model.VaultItemDraft
import com.example.authenticator.domain.model.VaultItemFields
import com.example.authenticator.domain.repository.SecretProtector
import com.example.authenticator.domain.repository.VaultItemRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class VaultItemRepositoryImpl @Inject constructor(
    private val dao: VaultItemDao,
    private val protector: SecretProtector,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) : VaultItemRepository {

    override fun observeItems(): Flow<List<VaultItem>> = dao.observeActive().map { rows -> rows.map { it.toDomain() } }

    override fun observeDeletedItems(): Flow<List<VaultItem>> = dao.observeDeleted().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getItems(): List<VaultItem> = withContext(io) { dao.getActive().map { it.toDomain() } }

    override suspend fun getItem(id: UUID): VaultItem? = withContext(io) { dao.getById(id)?.toDomain() }

    override suspend fun add(draft: VaultItemDraft): UUID = withContext(io) {
        val id = UUID.randomUUID()
        val now = clock.nowMillis()
        val encrypted = encrypt(id, draft.fields)
        dao.insert(
            VaultItemEntity(
                id = id,
                type = draft.type,
                title = draft.title.trim(),
                serviceIcon = draft.serviceIcon,
                encryptedData = encrypted.ciphertext,
                encryptionIv = encrypted.iv,
                isFavorite = draft.isFavorite,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
            ),
        )
        id
    }

    override suspend fun update(id: UUID, draft: VaultItemDraft) = withContext(io) {
        val existing = dao.getById(id) ?: return@withContext
        val encrypted = encrypt(id, draft.fields)
        dao.update(
            existing.copy(
                title = draft.title.trim(),
                serviceIcon = draft.serviceIcon,
                encryptedData = encrypted.ciphertext,
                encryptionIv = encrypted.iv,
                isFavorite = draft.isFavorite,
                updatedAt = clock.nowMillis(),
            ),
        )
    }

    override suspend fun setFavorite(id: UUID, favorite: Boolean) = withContext(io) {
        dao.setFavorite(id, favorite, clock.nowMillis())
    }

    override suspend fun delete(id: UUID) = withContext(io) { dao.softDelete(id, clock.nowMillis()) }

    override suspend fun restore(id: UUID) = withContext(io) { dao.restore(id) }

    override suspend fun deleteForever(id: UUID) = withContext(io) { dao.delete(id) }

    override fun decryptFields(item: VaultItem): VaultItemFields {
        val bytes = protector.decryptItem(item.id, item.data)
        try {
            return VaultItemCodec.decode(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private fun encrypt(id: UUID, fields: VaultItemFields): EncryptedSecret {
        val bytes = VaultItemCodec.encode(fields)
        try {
            return protector.encryptItem(id, bytes)
        } finally {
            bytes.fill(0)
        }
    }
}

internal fun VaultItemEntity.toDomain() = VaultItem(
    id = id,
    type = type,
    title = title,
    serviceIcon = serviceIcon,
    data = EncryptedSecret(ciphertext = encryptedData, iv = encryptionIv),
    isFavorite = isFavorite,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)
