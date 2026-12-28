package com.example.authenticator.domain.usecase

import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.domain.model.BackupPreview
import com.example.authenticator.domain.model.BackupPreviewItem
import com.example.authenticator.domain.model.BackupSelection
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.DuplicatePolicy
import com.example.authenticator.domain.model.RestoreResult
import com.example.authenticator.domain.model.VaultItemEntry
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.BackupRepository
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.repository.SecretProtector
import com.example.authenticator.domain.repository.VaultItemRepository
import java.util.UUID
import javax.inject.Inject

/** Decrypted data for a backup. Call [wipe] when done. */
class BackupData(
    val categories: List<Category>,
    val entries: List<BackupEntry>,
    val items: List<VaultItemEntry>,
) {
    val size: Int get() = entries.size + items.size

    fun wipe() = entries.forEach { it.wipe() }
}

/** Collects (and decrypts) the data selected for backup. */
class CollectBackupDataUseCase @Inject constructor(
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val vaultItems: VaultItemRepository,
    private val protector: SecretProtector,
) {
    suspend operator fun invoke(selection: BackupSelection): BackupData {
        val entries = ArrayList<BackupEntry>()
        try {
            if (selection.authenticators) {
                for (account in accounts.getAccounts()) {
                    entries += BackupEntry(
                        id = account.id,
                        issuer = account.issuer,
                        accountName = account.accountName,
                        secret = protector.decrypt(account.id, account.secret),
                        type = account.type,
                        algorithm = account.algorithm,
                        digits = account.digits,
                        period = account.period,
                        counter = account.counter,
                        categoryId = account.categoryId,
                        color = account.color,
                        icon = account.icon,
                        isFavorite = account.isFavorite,
                        sortOrder = account.sortOrder,
                        createdAt = account.createdAt,
                        updatedAt = account.updatedAt,
                    )
                }
            }
            val items = vaultItems.getItems()
                .filter { selection.includes(it.type) }
                .map { item ->
                    VaultItemEntry(
                        id = item.id,
                        type = item.type,
                        title = item.title,
                        serviceIcon = item.serviceIcon,
                        fields = vaultItems.decryptFields(item),
                        isFavorite = item.isFavorite,
                        createdAt = item.createdAt,
                        updatedAt = item.updatedAt,
                    )
                }
            val categoryList = if (selection.authenticators) categories.getCategories() else emptyList()
            return BackupData(categoryList, entries, items)
        } catch (e: Exception) {
            entries.forEach { it.wipe() }
            throw e
        }
    }
}

/** Exports the selected data into a password-encrypted backup file. */
class ExportBackupUseCase @Inject constructor(
    private val collect: CollectBackupDataUseCase,
    private val backups: BackupRepository,
) {
    /** @return the number of exported accounts and items. */
    suspend operator fun invoke(uri: String, password: CharArray, selection: BackupSelection = BackupSelection()): Int {
        val data = collect(selection)
        try {
            backups.export(uri, password, data.categories, data.entries, data.items)
            return data.size
        } finally {
            data.wipe()
        }
    }
}

/** Writes an automatic backup into the folder chosen for "Sync & Backup". Returns the file URI. */
class AutoBackupUseCase @Inject constructor(
    private val collect: CollectBackupDataUseCase,
    private val backups: BackupRepository,
) {
    suspend operator fun invoke(folderUri: String, selection: BackupSelection): String {
        val data = collect(selection)
        try {
            return backups.exportToFolder(folderUri, data.categories, data.entries, data.items)
        } finally {
            data.wipe()
        }
    }
}

/**
 * Plaintext CSV of saved logins (name, url, username, password, note), the column set
 * accepted by common password managers. Never run without an explicit user decision.
 */
class ExportLoginsCsvUseCase @Inject constructor(
    private val vaultItems: VaultItemRepository,
    private val backups: BackupRepository,
) {
    suspend operator fun invoke(uri: String): Int {
        val logins = vaultItems.getItems().filter { it.type == VaultItemType.LOGIN }
        val csv = buildString {
            append("name,url,username,password,note\r\n")
            for (item in logins) {
                val f = vaultItems.decryptFields(item)
                append(listOf(item.title, f.url, f.username, f.password, f.notes).joinToString(",") { Csv.escape(it) })
                append("\r\n")
            }
        }
        backups.writeText(uri, csv)
        return logins.size
    }
}

object Csv {
    /** RFC 4180 quoting; also neutralises spreadsheet formula injection. */
    fun escape(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }
}

/** Decrypts a backup and marks entries that duplicate existing accounts or items. */
class PreviewBackupUseCase @Inject constructor(
    private val accounts: AccountRepository,
    private val vaultItems: VaultItemRepository,
    private val backups: BackupRepository,
    private val findDuplicate: FindDuplicateUseCase,
) {
    suspend operator fun invoke(uri: String, password: CharArray): BackupPreview {
        val contents = backups.read(uri, password)
        val existing = findDuplicate.decryptAll(accounts.getAccounts())
        try {
            val items = contents.entries.map { entry ->
                val duplicate = DuplicateDetector.findDuplicate(
                    DuplicateCandidate(entry.id, entry.issuer, entry.accountName, entry.type, entry.secret),
                    existing,
                )
                BackupPreviewItem(entry, duplicate)
            }
            val existingItemIds = vaultItems.getItems().map { it.id }.toSet()
            val duplicateItems = contents.items.map { it.id }.filter { it in existingItemIds }.toSet()
            return BackupPreview(contents, items, duplicateItems)
        } finally {
            existing.forEach { it.secret.fill(0) }
        }
    }
}

/** Restores a previewed backup, skipping or replacing duplicates. Wipes the backup secrets afterwards. */
class RestoreBackupUseCase @Inject constructor(
    private val accounts: AccountRepository,
) {
    suspend operator fun invoke(preview: BackupPreview, policy: DuplicatePolicy): RestoreResult {
        val duplicates: Map<UUID, UUID> = preview.items
            .mapNotNull { item -> item.duplicateOf?.let { item.entry.id to it } }
            .toMap()
        return try {
            accounts.restore(preview.contents, duplicates, preview.duplicateVaultItems, policy)
        } finally {
            preview.contents.wipe()
        }
    }
}

/** Removes accounts and items that stayed in "Recently Deleted" longer than [RETENTION_MILLIS]. */
class PurgeDeletedUseCase @Inject constructor(
    private val accounts: AccountRepository,
) {
    suspend operator fun invoke(nowMillis: Long) = accounts.purgeDeleted(nowMillis - RETENTION_MILLIS)

    companion object {
        const val RETENTION_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}
