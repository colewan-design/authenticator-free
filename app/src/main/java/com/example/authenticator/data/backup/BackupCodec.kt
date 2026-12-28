package com.example.authenticator.data.backup

import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.crypto.InvalidBase32Exception
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpLimits
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.BackupException
import com.example.authenticator.domain.model.AccountAppearance
import com.example.authenticator.domain.model.BackupContents
import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.VaultItemEntry
import com.example.authenticator.domain.model.VaultItemFields
import com.example.authenticator.domain.model.VaultItemType
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class BackupPayloadDto(
    val format: String,
    val version: Int,
    val exportedAt: Long,
    val categories: List<BackupCategoryDto> = emptyList(),
    val accounts: List<BackupAccountDto> = emptyList(),
    /** Payload v2: password-vault items. */
    val items: List<BackupItemDto> = emptyList(),
)

@Serializable
internal data class BackupItemDto(
    val id: String,
    val type: String,
    val title: String,
    val serviceIcon: String = "",
    val fields: VaultItemFields = VaultItemFields(),
    val isFavorite: Boolean = false,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    override fun toString(): String = "BackupItemDto(id=$id, type=$type, fields=<redacted>)"
}

@Serializable
internal data class BackupCategoryDto(
    val id: String,
    val name: String,
    val color: String,
    val sortOrder: Int = 0,
)

@Serializable
internal data class BackupAccountDto(
    val id: String,
    val issuer: String = "",
    val accountName: String = "",
    /** Base32 secret. Only ever exists inside the encrypted payload. */
    val secret: String,
    val type: String,
    val algorithm: String = "SHA1",
    val digits: Int = OtpLimits.DEFAULT_DIGITS,
    val period: Int = OtpLimits.DEFAULT_PERIOD_SECONDS,
    val counter: Long = 0,
    val categoryId: String? = null,
    val color: String = "",
    val icon: String = AccountAppearance.DEFAULT_ICON,
    val isFavorite: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    override fun toString(): String = "BackupAccountDto(id=$id, secret=<redacted>)"
}

/**
 * JSON payload that sits inside the encrypted backup container. Every field is
 * validated on import with the same limits as manual entry; entries that fail
 * validation are counted and skipped instead of aborting the whole restore.
 */
object BackupCodec {
    const val FORMAT = "com.example.authenticator.backup"

    /** v1: accounts and categories. v2: adds password-vault items. */
    const val PAYLOAD_VERSION = 2
    private val SUPPORTED_VERSIONS = 1..PAYLOAD_VERSION
    private const val MAX_ENTRIES = 10_000
    private const val MAX_CATEGORY_NAME = 64
    private const val MAX_ITEM_TITLE = 128

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(
        categories: List<Category>,
        entries: List<BackupEntry>,
        exportedAt: Long,
        items: List<VaultItemEntry> = emptyList(),
    ): ByteArray {
        val payload = BackupPayloadDto(
            format = FORMAT,
            version = PAYLOAD_VERSION,
            exportedAt = exportedAt,
            categories = categories.map { BackupCategoryDto(it.id.toString(), it.name, it.color, it.sortOrder) },
            accounts = entries.map { entry ->
                BackupAccountDto(
                    id = entry.id.toString(),
                    issuer = entry.issuer,
                    accountName = entry.accountName,
                    secret = Base32Decoder.encode(entry.secret),
                    type = entry.type.name,
                    algorithm = entry.algorithm.name,
                    digits = entry.digits,
                    period = entry.period,
                    counter = entry.counter,
                    categoryId = entry.categoryId?.toString(),
                    color = entry.color,
                    icon = entry.icon,
                    isFavorite = entry.isFavorite,
                    sortOrder = entry.sortOrder,
                    createdAt = entry.createdAt,
                    updatedAt = entry.updatedAt,
                )
            },
            items = items.map { item ->
                BackupItemDto(
                    id = item.id.toString(),
                    type = item.type.name,
                    title = item.title,
                    serviceIcon = item.serviceIcon,
                    fields = item.fields,
                    isFavorite = item.isFavorite,
                    createdAt = item.createdAt,
                    updatedAt = item.updatedAt,
                )
            },
        )
        return json.encodeToString(BackupPayloadDto.serializer(), payload).toByteArray(StandardCharsets.UTF_8)
    }

    fun decode(bytes: ByteArray): BackupContents {
        val payload = try {
            json.decodeFromString(BackupPayloadDto.serializer(), String(bytes, StandardCharsets.UTF_8))
        } catch (e: SerializationException) {
            throw BackupException(BackupException.Reason.INVALID_CONTENT, e)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.INVALID_CONTENT, e)
        }
        if (payload.format != FORMAT) throw BackupException(BackupException.Reason.INVALID_CONTENT)
        if (payload.version !in SUPPORTED_VERSIONS) throw BackupException(BackupException.Reason.UNSUPPORTED_VERSION)
        if (payload.accounts.size > MAX_ENTRIES || payload.categories.size > MAX_ENTRIES || payload.items.size > MAX_ENTRIES) {
            throw BackupException(BackupException.Reason.INVALID_CONTENT)
        }

        val categories = payload.categories.mapNotNull(::toCategory).distinctBy { it.id }
        val categoryIds = categories.map { it.id }.toSet()
        var invalid = 0
        val entries = ArrayList<BackupEntry>(payload.accounts.size)
        val seenIds = HashSet<UUID>()
        for (dto in payload.accounts) {
            val entry = toEntry(dto, categoryIds)
            if (entry == null || !seenIds.add(entry.id)) {
                entry?.wipe()
                invalid++
            } else {
                entries += entry
            }
        }
        val items = ArrayList<VaultItemEntry>(payload.items.size)
        val seenItemIds = HashSet<UUID>()
        for (dto in payload.items) {
            val item = toItem(dto)
            if (item == null || !seenItemIds.add(item.id)) invalid++ else items += item
        }
        return BackupContents(payload.exportedAt, categories, entries, invalid, items)
    }

    private fun toItem(dto: BackupItemDto): VaultItemEntry? {
        val id = dto.id.toUuidOrNull() ?: return null
        val type = VaultItemType.entries.firstOrNull { it.name == dto.type } ?: return null
        val title = dto.title.trim()
        if (title.isEmpty() || title.length > MAX_ITEM_TITLE) return null
        return VaultItemEntry(
            id = id,
            type = type,
            title = title,
            serviceIcon = dto.serviceIcon.take(64),
            fields = dto.fields,
            isFavorite = dto.isFavorite,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
        )
    }

    private fun toCategory(dto: BackupCategoryDto): Category? {
        val id = dto.id.toUuidOrNull() ?: return null
        val name = dto.name.trim()
        if (name.isEmpty() || name.length > MAX_CATEGORY_NAME) return null
        val color = dto.color.takeIf(AccountAppearance::isValidColor) ?: AccountAppearance.COLORS.first()
        return Category(id, name, color, dto.sortOrder)
    }

    private fun toEntry(dto: BackupAccountDto, categoryIds: Set<UUID>): BackupEntry? {
        val id = dto.id.toUuidOrNull() ?: return null
        val type = OtpType.fromName(dto.type) ?: return null
        val algorithm = OtpAlgorithm.fromName(dto.algorithm) ?: return null
        if (dto.digits !in OtpLimits.SUPPORTED_DIGITS) return null
        val period = if (type == OtpType.TOTP) {
            dto.period.takeIf { it in OtpLimits.MIN_PERIOD_SECONDS..OtpLimits.MAX_PERIOD_SECONDS } ?: return null
        } else {
            OtpLimits.DEFAULT_PERIOD_SECONDS
        }
        if (dto.counter < 0) return null
        val issuer = dto.issuer.trim()
        val accountName = dto.accountName.trim()
        if (issuer.isEmpty() && accountName.isEmpty()) return null
        if (issuer.length > OtpLimits.MAX_LABEL_LENGTH || accountName.length > OtpLimits.MAX_LABEL_LENGTH) return null

        val secret = try {
            Base32Decoder.decode(dto.secret)
        } catch (_: InvalidBase32Exception) {
            return null
        }
        if (secret.size !in OtpLimits.MIN_SECRET_BYTES..OtpLimits.MAX_SECRET_BYTES) {
            secret.fill(0)
            return null
        }

        return BackupEntry(
            id = id,
            issuer = issuer,
            accountName = accountName,
            secret = secret,
            type = type,
            algorithm = algorithm,
            digits = dto.digits,
            period = period,
            counter = dto.counter,
            categoryId = dto.categoryId?.toUuidOrNull()?.takeIf { it in categoryIds },
            color = dto.color.takeIf(AccountAppearance::isValidColor)
                ?: AccountAppearance.defaultColorFor(issuer.ifBlank { accountName }),
            icon = dto.icon.takeIf(AccountAppearance::isValidIcon) ?: AccountAppearance.DEFAULT_ICON,
            isFavorite = dto.isFavorite,
            sortOrder = dto.sortOrder,
            createdAt = dto.createdAt,
            updatedAt = dto.updatedAt,
        )
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (_: IllegalArgumentException) {
        null
    }
}
