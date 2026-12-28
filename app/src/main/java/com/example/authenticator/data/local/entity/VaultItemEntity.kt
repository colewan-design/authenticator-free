package com.example.authenticator.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.authenticator.domain.model.VaultItemType
import java.util.UUID

/**
 * Password-vault item (schema v3). Typed fields are stored only as one AES-256-GCM
 * ciphertext in [encryptedData]; [title] and [serviceIcon] are kept readable so the list
 * can be shown and searched without decrypting.
 */
@Entity(
    tableName = "vault_items",
    indices = [Index(value = ["type"]), Index(value = ["deletedAt"])],
)
data class VaultItemEntity(
    @PrimaryKey val id: UUID,
    val type: VaultItemType,
    val title: String,
    val serviceIcon: String,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val encryptedData: ByteArray,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val encryptionIv: ByteArray,
    val isFavorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VaultItemEntity) return false
        return id == other.id && type == other.type && title == other.title && serviceIcon == other.serviceIcon &&
            encryptedData.contentEquals(other.encryptedData) && encryptionIv.contentEquals(other.encryptionIv) &&
            isFavorite == other.isFavorite && createdAt == other.createdAt && updatedAt == other.updatedAt &&
            deletedAt == other.deletedAt
    }

    override fun hashCode(): Int = 31 * id.hashCode() + encryptedData.contentHashCode()

    override fun toString(): String = "VaultItemEntity(id=$id, type=$type, title=$title, data=<redacted>)"
}
