package com.example.authenticator.domain.model

import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import java.util.UUID

/** One decrypted account from a backup file. Call [wipe] when done. */
class BackupEntry(
    val id: UUID,
    val issuer: String,
    val accountName: String,
    val secret: ByteArray,
    val type: OtpType,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val period: Int,
    val counter: Long,
    val categoryId: UUID?,
    val color: String,
    val icon: String,
    val isFavorite: Boolean,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long,
) {
    val displayTitle: String get() = issuer.ifBlank { accountName }

    fun wipe() = secret.fill(0)

    override fun toString(): String = "BackupEntry(id=$id, issuer=$issuer, secret=<redacted>)"
}

/** One decrypted password-vault item from a backup. */
data class VaultItemEntry(
    val id: UUID,
    val type: VaultItemType,
    val title: String,
    val serviceIcon: String,
    val fields: VaultItemFields,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
) {
    override fun toString(): String = "VaultItemEntry(id=$id, type=$type, title=$title, fields=<redacted>)"
}

/** Validated, decrypted backup contents. */
class BackupContents(
    val exportedAt: Long,
    val categories: List<Category>,
    val entries: List<BackupEntry>,
    /** Entries that failed validation and will not be restored. */
    val invalidEntries: Int,
    val items: List<VaultItemEntry> = emptyList(),
) {
    fun wipe() = entries.forEach { it.wipe() }
}

enum class DuplicatePolicy { SKIP, REPLACE }

data class BackupPreviewItem(
    val entry: BackupEntry,
    /** Existing account this entry duplicates, if any. */
    val duplicateOf: UUID?,
)

class BackupPreview(
    val contents: BackupContents,
    val items: List<BackupPreviewItem>,
    /** Vault items that already exist (same id). */
    val duplicateVaultItems: Set<UUID> = emptySet(),
) {
    val duplicateCount: Int get() = items.count { it.duplicateOf != null } + duplicateVaultItems.size
    val newCount: Int get() = items.size + contents.items.size - duplicateCount
}

data class RestoreResult(
    val added: Int,
    val replaced: Int,
    val skipped: Int,
    val categoriesAdded: Int,
)
