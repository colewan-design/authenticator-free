package com.example.authenticator.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import java.util.UUID

/**
 * Persistent account row. The secret is stored only as AES-256-GCM ciphertext with its
 * nonce; generated codes and plaintext secrets are never persisted.
 */
@Entity(
    tableName = "accounts",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["categoryId"]),
        // Added in schema version 2 for duplicate detection by label.
        Index(value = ["issuer", "accountName"]),
    ],
)
data class AccountEntity(
    @PrimaryKey val id: UUID,
    val issuer: String,
    val accountName: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val encryptedSecret: ByteArray,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val encryptionIv: ByteArray,
    val otpType: OtpType,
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
    /** Schema v3: set while the account is in "Recently Deleted". */
    val deletedAt: Long? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AccountEntity) return false
        return id == other.id && issuer == other.issuer && accountName == other.accountName &&
            encryptedSecret.contentEquals(other.encryptedSecret) && encryptionIv.contentEquals(other.encryptionIv) &&
            otpType == other.otpType && algorithm == other.algorithm && digits == other.digits &&
            period == other.period && counter == other.counter && categoryId == other.categoryId &&
            color == other.color && icon == other.icon && isFavorite == other.isFavorite &&
            sortOrder == other.sortOrder && createdAt == other.createdAt && updatedAt == other.updatedAt &&
            deletedAt == other.deletedAt
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + encryptedSecret.contentHashCode()
        result = 31 * result + encryptionIv.contentHashCode()
        result = 31 * result + counter.hashCode()
        result = 31 * result + updatedAt.hashCode()
        return result
    }

    override fun toString(): String = "AccountEntity(id=$id, issuer=$issuer, secret=<redacted>)"
}
