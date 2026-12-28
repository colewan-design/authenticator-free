package com.example.authenticator.domain.model

import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import java.util.UUID

/** AES-GCM ciphertext of an account secret. Opaque outside the security layer. */
class EncryptedSecret(val ciphertext: ByteArray, val iv: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is EncryptedSecret && ciphertext.contentEquals(other.ciphertext) && iv.contentEquals(other.iv)

    override fun hashCode(): Int = 31 * ciphertext.contentHashCode() + iv.contentHashCode()

    override fun toString(): String = "EncryptedSecret(<redacted>)"
}

/** A registered authenticator account. Never contains the plaintext secret. */
data class Account(
    val id: UUID,
    val issuer: String,
    val accountName: String,
    val secret: EncryptedSecret,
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
    /** Set while the account is in "Recently Deleted". */
    val deletedAt: Long? = null,
) {
    /** Name shown as the card title: the issuer, or the account name when no issuer is set. */
    val displayTitle: String get() = issuer.ifBlank { accountName }
    val displaySubtitle: String get() = if (issuer.isBlank()) "" else accountName
}

/**
 * Input for creating an account. Holds the raw secret; call [wipe] once it has been
 * encrypted or discarded.
 */
class NewAccount(
    val issuer: String,
    val accountName: String,
    val secret: ByteArray,
    val type: OtpType,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val period: Int,
    val counter: Long,
    val categoryId: UUID? = null,
    val color: String? = null,
    val icon: String = AccountAppearance.DEFAULT_ICON,
    val isFavorite: Boolean = false,
) {
    fun wipe() = secret.fill(0)

    override fun toString(): String = "NewAccount(issuer=$issuer, accountName=$accountName, secret=<redacted>)"
}

/** Editable, non-secret metadata. */
data class AccountMetadata(
    val issuer: String,
    val accountName: String,
    val categoryId: UUID?,
    val color: String,
    val icon: String,
    val isFavorite: Boolean,
)

data class Category(
    val id: UUID,
    val name: String,
    val color: String,
    val sortOrder: Int,
)
