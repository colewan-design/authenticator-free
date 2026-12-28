package com.example.authenticator.domain.model

import java.util.UUID
import kotlinx.serialization.Serializable

/** Item types of the Passwords area (reference: "Choose Item Type"). */
enum class VaultItemType(val label: String, val singular: String) {
    LOGIN("Login", "Login"),
    CARD("Credit Card", "Credit card"),
    NOTE("Notes", "Note"),
    IDENTITY("Identities", "Identity"),
}

/**
 * A stored password-vault item. Only the title, type, icon and flags are readable;
 * every field the user types (username, password, card number, note text, ...) is in
 * [data], encrypted with AES-256-GCM.
 */
data class VaultItem(
    val id: UUID,
    val type: VaultItemType,
    val title: String,
    val serviceIcon: String,
    val data: EncryptedSecret,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

/**
 * Decrypted item fields. One flat structure for all types keeps the encrypted payload
 * format simple; each type uses its own subset.
 */
@Serializable
data class VaultItemFields(
    // Login
    val username: String = "",
    val password: String = "",
    val url: String = "",
    // Credit card
    val cardholder: String = "",
    val cardNumber: String = "",
    val expiry: String = "",
    val cvv: String = "",
    // Identity
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val address: String = "",
    val idNumber: String = "",
    // All types
    val notes: String = "",
) {
    override fun toString(): String = "VaultItemFields(<redacted>)"
}

/** Input for creating or updating an item. */
data class VaultItemDraft(
    val type: VaultItemType,
    val title: String,
    val serviceIcon: String,
    val fields: VaultItemFields,
    val isFavorite: Boolean = false,
) {
    override fun toString(): String = "VaultItemDraft(type=$type, title=$title, fields=<redacted>)"
}

/** A deleted account or item awaiting permanent removal (reference: "Recently Deleted"). */
sealed interface TrashEntry {
    val id: UUID
    val title: String
    val deletedAt: Long

    data class DeletedAccount(val account: Account) : TrashEntry {
        override val id: UUID get() = account.id
        override val title: String get() = account.displayTitle
        override val deletedAt: Long get() = account.deletedAt ?: 0L
    }

    data class DeletedItem(val item: VaultItem) : TrashEntry {
        override val id: UUID get() = item.id
        override val title: String get() = item.title
        override val deletedAt: Long get() = item.deletedAt ?: 0L
    }
}

/** What a backup contains (reference: "Select data to include"). */
data class BackupSelection(
    val authenticators: Boolean = true,
    val logins: Boolean = true,
    val cards: Boolean = true,
    val notes: Boolean = true,
    val identities: Boolean = true,
) {
    fun includes(type: VaultItemType): Boolean = when (type) {
        VaultItemType.LOGIN -> logins
        VaultItemType.CARD -> cards
        VaultItemType.NOTE -> notes
        VaultItemType.IDENTITY -> identities
    }

    fun toKeys(): Set<String> = buildSet {
        if (authenticators) add(KEY_2FA)
        if (logins) add(VaultItemType.LOGIN.name)
        if (cards) add(VaultItemType.CARD.name)
        if (notes) add(VaultItemType.NOTE.name)
        if (identities) add(VaultItemType.IDENTITY.name)
    }

    companion object {
        const val KEY_2FA = "TOTP"

        fun fromKeys(keys: Set<String>?): BackupSelection = if (keys == null) {
            BackupSelection()
        } else {
            BackupSelection(
                authenticators = KEY_2FA in keys,
                logins = VaultItemType.LOGIN.name in keys,
                cards = VaultItemType.CARD.name in keys,
                notes = VaultItemType.NOTE.name in keys,
                identities = VaultItemType.IDENTITY.name in keys,
            )
        }
    }
}
