package com.example.authenticator.domain.repository

import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.AccountMetadata
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.model.AppSettings
import com.example.authenticator.domain.model.BackupContents
import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.domain.model.BackupSelection
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.DuplicatePolicy
import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.domain.model.LockTimeout
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.model.RestoreResult
import com.example.authenticator.domain.model.ThemeMode
import com.example.authenticator.domain.model.VaultItem
import com.example.authenticator.domain.model.VaultItemDraft
import com.example.authenticator.domain.model.VaultItemEntry
import com.example.authenticator.domain.model.VaultItemFields
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Encrypts and decrypts secrets with the vault key. Implemented by the security layer. */
interface SecretProtector {
    fun encrypt(accountId: UUID, secret: ByteArray): EncryptedSecret

    /** Returns the plaintext secret. The caller must wipe it with `fill(0)` after use. */
    fun decrypt(accountId: UUID, encrypted: EncryptedSecret): ByteArray

    /** Encrypts a password-vault item payload, bound to the item id. */
    fun encryptItem(itemId: UUID, data: ByteArray): EncryptedSecret

    fun decryptItem(itemId: UUID, encrypted: EncryptedSecret): ByteArray

    fun isUnlocked(): Boolean
}

interface AccountRepository {
    /** Active (not deleted) accounts. */
    fun observeAccounts(): Flow<List<Account>>
    fun observeAccount(id: UUID): Flow<Account?>
    fun observeDeletedAccounts(): Flow<List<Account>>
    suspend fun getAccounts(): List<Account>
    suspend fun getAccount(id: UUID): Account?

    /** Active accounts. */
    suspend fun count(): Int

    /** Every stored row, deleted ones included (they still hold encrypted secrets). */
    suspend fun countIncludingDeleted(): Int

    /** Encrypts and stores [account]. Wipes the secret in [account]. Returns the new id. */
    suspend fun addAccount(account: NewAccount): UUID

    suspend fun updateMetadata(id: UUID, metadata: AccountMetadata)
    suspend fun setFavorite(id: UUID, favorite: Boolean)

    /** Moves the account to "Recently Deleted". */
    suspend fun deleteAccount(id: UUID)
    suspend fun restoreAccount(id: UUID)
    suspend fun deleteAccountForever(id: UUID)

    /** Atomically increments the HOTP counter and returns the new value, or null for non-HOTP accounts. */
    suspend fun incrementCounter(id: UUID): Long?
    suspend fun setCounter(id: UUID, counter: Long)

    suspend fun reorder(idsInOrder: List<UUID>)

    /** Applies a backup restore (accounts, categories and vault items) in one database transaction. */
    suspend fun restore(
        contents: BackupContents,
        duplicates: Map<UUID, UUID>,
        duplicateItems: Set<UUID>,
        policy: DuplicatePolicy,
    ): RestoreResult

    /** Permanently removes accounts and items deleted before [before] (epoch ms). */
    suspend fun purgeDeleted(before: Long)

    suspend fun deleteAll()
}

interface VaultItemRepository {
    fun observeItems(): Flow<List<VaultItem>>
    fun observeDeletedItems(): Flow<List<VaultItem>>
    suspend fun getItems(): List<VaultItem>
    suspend fun getItem(id: UUID): VaultItem?
    suspend fun add(draft: VaultItemDraft): UUID
    suspend fun update(id: UUID, draft: VaultItemDraft)
    suspend fun setFavorite(id: UUID, favorite: Boolean)
    suspend fun delete(id: UUID)
    suspend fun restore(id: UUID)
    suspend fun deleteForever(id: UUID)
    fun decryptFields(item: VaultItem): VaultItemFields
}

interface CategoryRepository {
    fun observeCategories(): Flow<List<Category>>
    suspend fun getCategories(): List<Category>
    suspend fun addCategory(name: String, color: String): UUID
    suspend fun updateCategory(category: Category)
    suspend fun deleteCategory(id: UUID)
    suspend fun reorder(idsInOrder: List<UUID>)
    suspend fun deleteAll()
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setLockTimeout(timeout: LockTimeout)
    suspend fun setScreenshotProtection(enabled: Boolean)
    suspend fun setSortOrder(order: AccountSortOrder)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setShowTwoFaGuide(show: Boolean)
    suspend fun setBackupSelection(selection: BackupSelection)
    suspend fun setAutoBackup(enabled: Boolean, folder: String?)
    suspend fun recordBackup(at: Long, error: String?)
    suspend fun addWrittenFile(uri: String)
    suspend fun removeWrittenFile(uri: String)
    suspend fun clear()
}

/** A file the app wrote through the Storage Access Framework. */
data class StoredFileInfo(val uri: String, val name: String, val sizeBytes: Long?)

/**
 * Encrypted backup files chosen through the Storage Access Framework. URIs are passed
 * as strings to keep the domain layer free of Android types.
 */
interface BackupRepository {
    /** Serialises, encrypts with [password] and writes the backup to [uri]. */
    suspend fun export(
        uri: String,
        password: CharArray,
        categories: List<Category>,
        entries: List<BackupEntry>,
        items: List<VaultItemEntry>,
    )

    /** Writes a backup encrypted with the stored auto-backup key into [folderUri]; returns the file URI. */
    suspend fun exportToFolder(
        folderUri: String,
        categories: List<Category>,
        entries: List<BackupEntry>,
        items: List<VaultItemEntry>,
    ): String

    /** Reads, authenticates, decrypts and validates the backup at [uri]. */
    suspend fun read(uri: String, password: CharArray): BackupContents

    /** Writes plain text (CSV export) to [uri]. */
    suspend fun writeText(uri: String, text: String)

    suspend fun fileInfo(uri: String): StoredFileInfo?
    suspend fun deleteFile(uri: String): Boolean

    /** Derives and stores (encrypted with the vault key) the key used for automatic backups. */
    suspend fun setAutoBackupPassword(password: CharArray)
    suspend fun clearAutoBackupKey()
    fun hasAutoBackupKey(): Boolean
}
