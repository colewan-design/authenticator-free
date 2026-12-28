package com.example.authenticator.data.repository

import androidx.room.withTransaction
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.data.local.AuthenticatorDatabase
import com.example.authenticator.data.local.dao.AccountDao
import com.example.authenticator.data.local.dao.CategoryDao
import com.example.authenticator.data.local.dao.VaultItemDao
import com.example.authenticator.data.local.entity.AccountEntity
import com.example.authenticator.data.local.entity.CategoryEntity
import com.example.authenticator.data.local.entity.VaultItemEntity
import com.example.authenticator.data.vault.VaultItemCodec
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.AccountAppearance
import com.example.authenticator.domain.model.AccountMetadata
import com.example.authenticator.domain.model.BackupContents
import com.example.authenticator.domain.model.DuplicatePolicy
import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.model.RestoreResult
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.SecretProtector
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val database: AuthenticatorDatabase,
    private val accountDao: AccountDao,
    private val categoryDao: CategoryDao,
    private val vaultItemDao: VaultItemDao,
    private val protector: SecretProtector,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) : AccountRepository {

    override fun observeAccounts(): Flow<List<Account>> =
        accountDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeAccount(id: UUID): Flow<Account?> =
        accountDao.observeById(id).map { it?.toDomain() }

    override fun observeDeletedAccounts(): Flow<List<Account>> =
        accountDao.observeDeleted().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getAccounts(): List<Account> = withContext(io) { accountDao.getAll().map { it.toDomain() } }

    override suspend fun getAccount(id: UUID): Account? = withContext(io) { accountDao.getById(id)?.toDomain() }

    override suspend fun count(): Int = withContext(io) { accountDao.count() }

    override suspend fun countIncludingDeleted(): Int = withContext(io) {
        accountDao.countAll() + vaultItemDao.countAll()
    }

    override suspend fun addAccount(account: NewAccount): UUID = withContext(io) {
        val id = UUID.randomUUID()
        val now = clock.nowMillis()
        val encrypted = try {
            protector.encrypt(id, account.secret)
        } finally {
            account.wipe()
        }
        database.withTransaction {
            accountDao.insert(
                AccountEntity(
                    id = id,
                    issuer = account.issuer,
                    accountName = account.accountName,
                    encryptedSecret = encrypted.ciphertext,
                    encryptionIv = encrypted.iv,
                    otpType = account.type,
                    algorithm = account.algorithm,
                    digits = account.digits,
                    period = account.period,
                    counter = account.counter,
                    categoryId = account.categoryId,
                    color = account.color ?: AccountAppearance.defaultColorFor(account.issuer.ifBlank { account.accountName }),
                    icon = account.icon,
                    isFavorite = account.isFavorite,
                    sortOrder = accountDao.maxSortOrder() + 1,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
        id
    }

    override suspend fun updateMetadata(id: UUID, metadata: AccountMetadata) = withContext(io) {
        accountDao.updateMetadata(
            id = id,
            issuer = metadata.issuer,
            accountName = metadata.accountName,
            categoryId = metadata.categoryId,
            color = metadata.color,
            icon = metadata.icon,
            isFavorite = metadata.isFavorite,
            now = clock.nowMillis(),
        )
    }

    override suspend fun setFavorite(id: UUID, favorite: Boolean) = withContext(io) {
        accountDao.setFavorite(id, favorite, clock.nowMillis())
    }

    override suspend fun deleteAccount(id: UUID) = withContext(io) { accountDao.softDelete(id, clock.nowMillis()) }

    override suspend fun restoreAccount(id: UUID) = withContext(io) { accountDao.restore(id) }

    override suspend fun deleteAccountForever(id: UUID) = withContext(io) { accountDao.delete(id) }

    override suspend fun purgeDeleted(before: Long) = withContext(io) {
        database.withTransaction {
            accountDao.purgeDeleted(before)
            vaultItemDao.purgeDeleted(before)
        }
    }

    override suspend fun incrementCounter(id: UUID): Long? = withContext(io) {
        accountDao.incrementCounter(id, clock.nowMillis())
    }

    override suspend fun setCounter(id: UUID, counter: Long) = withContext(io) {
        require(counter >= 0) { "Counter must not be negative" }
        accountDao.setCounter(id, counter, clock.nowMillis())
    }

    override suspend fun reorder(idsInOrder: List<UUID>) = withContext(io) { accountDao.reorder(idsInOrder) }

    override suspend fun restore(
        contents: BackupContents,
        duplicates: Map<UUID, UUID>,
        duplicateItems: Set<UUID>,
        policy: DuplicatePolicy,
    ): RestoreResult = withContext(io) {
        database.withTransaction {
            val now = clock.nowMillis()

            // Categories: reuse an existing category with the same id or name.
            val existingCategories = categoryDao.getAll()
            val categoryMap = HashMap<UUID, UUID>()
            var nextCategoryOrder = categoryDao.maxSortOrder() + 1
            var categoriesAdded = 0
            for (category in contents.categories.sortedBy { it.sortOrder }) {
                val match = existingCategories.firstOrNull { it.id == category.id }
                    ?: existingCategories.firstOrNull { it.name.equals(category.name, ignoreCase = true) }
                if (match != null) {
                    categoryMap[category.id] = match.id
                } else {
                    categoryDao.insert(CategoryEntity(category.id, category.name, category.color, nextCategoryOrder++))
                    categoryMap[category.id] = category.id
                    categoriesAdded++
                }
            }

            // Accounts: appended after existing ones, keeping the backup's relative order.
            var nextOrder = accountDao.maxSortOrder() + 1
            var added = 0
            var replaced = 0
            var skipped = 0
            for (entry in contents.entries.sortedBy { it.sortOrder }) {
                val categoryId = entry.categoryId?.let { categoryMap[it] }
                val duplicateId = duplicates[entry.id]
                val existing = duplicateId?.let { accountDao.getById(it) }
                if (existing != null) {
                    if (policy == DuplicatePolicy.SKIP) {
                        skipped++
                        continue
                    }
                    val encrypted = protector.encrypt(existing.id, entry.secret)
                    accountDao.update(
                        existing.copy(
                            issuer = entry.issuer,
                            accountName = entry.accountName,
                            encryptedSecret = encrypted.ciphertext,
                            encryptionIv = encrypted.iv,
                            otpType = entry.type,
                            algorithm = entry.algorithm,
                            digits = entry.digits,
                            period = entry.period,
                            counter = entry.counter,
                            categoryId = categoryId,
                            color = entry.color,
                            icon = entry.icon,
                            isFavorite = entry.isFavorite,
                            updatedAt = now,
                        ),
                    )
                    replaced++
                } else {
                    val id = if (accountDao.getById(entry.id) == null) entry.id else UUID.randomUUID()
                    val encrypted = protector.encrypt(id, entry.secret)
                    accountDao.insert(
                        AccountEntity(
                            id = id,
                            issuer = entry.issuer,
                            accountName = entry.accountName,
                            encryptedSecret = encrypted.ciphertext,
                            encryptionIv = encrypted.iv,
                            otpType = entry.type,
                            algorithm = entry.algorithm,
                            digits = entry.digits,
                            period = entry.period,
                            counter = entry.counter,
                            categoryId = categoryId,
                            color = entry.color,
                            icon = entry.icon,
                            isFavorite = entry.isFavorite,
                            sortOrder = nextOrder++,
                            createdAt = if (entry.createdAt > 0) entry.createdAt else now,
                            updatedAt = now,
                        ),
                    )
                    added++
                }
            }

            // Password-vault items: same skip/replace policy, matched by id.
            for (item in contents.items) {
                val payload = VaultItemCodec.encode(item.fields)
                try {
                    val existing = vaultItemDao.getById(item.id)
                    if (existing != null && item.id in duplicateItems) {
                        if (policy == DuplicatePolicy.SKIP) {
                            skipped++
                            continue
                        }
                        val encrypted = protector.encryptItem(existing.id, payload)
                        vaultItemDao.update(
                            existing.copy(
                                type = item.type,
                                title = item.title,
                                serviceIcon = item.serviceIcon,
                                encryptedData = encrypted.ciphertext,
                                encryptionIv = encrypted.iv,
                                isFavorite = item.isFavorite,
                                updatedAt = now,
                                deletedAt = null,
                            ),
                        )
                        replaced++
                    } else {
                        val id = if (existing == null) item.id else UUID.randomUUID()
                        val encrypted = protector.encryptItem(id, payload)
                        vaultItemDao.insert(
                            VaultItemEntity(
                                id = id,
                                type = item.type,
                                title = item.title,
                                serviceIcon = item.serviceIcon,
                                encryptedData = encrypted.ciphertext,
                                encryptionIv = encrypted.iv,
                                isFavorite = item.isFavorite,
                                createdAt = if (item.createdAt > 0) item.createdAt else now,
                                updatedAt = now,
                                deletedAt = null,
                            ),
                        )
                        added++
                    }
                } finally {
                    payload.fill(0)
                }
            }
            RestoreResult(added = added, replaced = replaced, skipped = skipped, categoriesAdded = categoriesAdded)
        }
    }

    override suspend fun deleteAll() = withContext(io) {
        database.withTransaction {
            accountDao.deleteAll()
            vaultItemDao.deleteAll()
        }
    }

    private fun AccountEntity.toDomain() = Account(
        id = id,
        issuer = issuer,
        accountName = accountName,
        secret = EncryptedSecret(ciphertext = encryptedSecret, iv = encryptionIv),
        type = otpType,
        algorithm = algorithm,
        digits = digits,
        period = period,
        counter = counter,
        categoryId = categoryId,
        color = color,
        icon = icon,
        isFavorite = isFavorite,
        sortOrder = sortOrder,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )
}
