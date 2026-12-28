package com.example.authenticator.core.crypto

import java.util.Base64

/** One batch of accounts from an `otpauth-migration://offline?data=…` QR code. */
class MigrationBatch(
    val accounts: List<OtpAuthData>,
    /** Entries that were present but unsupported (e.g. MD5) or invalid. */
    val skipped: Int,
    /** 0-based index and total number of QR codes in the export. */
    val batchIndex: Int,
    val batchSize: Int,
) {
    fun wipe() = accounts.forEach { it.wipe() }
}

sealed interface MigrationParseResult {
    class Success(val batch: MigrationBatch) : MigrationParseResult
    data class Failure(val error: OtpAuthError) : MigrationParseResult
}

/**
 * Reads the account-transfer QR codes exported by Google Authenticator
 * ("Transfer accounts → Export accounts").
 *
 * The payload is a base64-encoded protocol-buffer message (`MigrationPayload`) whose
 * layout is publicly documented by several open-source authenticators:
 *
 * ```
 * MigrationPayload { repeated OtpParameters otp_parameters = 1; int32 version = 2;
 *                    int32 batch_size = 3; int32 batch_index = 4; int32 batch_id = 5; }
 * OtpParameters    { bytes secret = 1; string name = 2; string issuer = 3;
 *                    Algorithm algorithm = 4; DigitCount digits = 5; OtpType type = 6;
 *                    int64 counter = 7; }
 * ```
 *
 * This is a plain wire-format reader (no cryptography). Every account is validated with
 * the same limits as a normal `otpauth://` code.
 */
object GoogleAuthMigrationParser {
    private const val SCHEME = "otpauth-migration://"
    private const val MAX_ACCOUNTS = 500

    fun isMigrationUri(raw: String): Boolean = raw.trim().startsWith(SCHEME, ignoreCase = true)

    fun parse(raw: String): MigrationParseResult {
        val input = raw.trim()
        if (!isMigrationUri(input)) return MigrationParseResult.Failure(OtpAuthError.NOT_OTPAUTH)
        if (input.length > 64 * 1024) return MigrationParseResult.Failure(OtpAuthError.TOO_LONG)
        val query = input.substringAfter('?', "")
        val encoded = query.split('&')
            .firstOrNull { it.startsWith("data=", ignoreCase = true) }
            ?.substringAfter('=')
            ?: return MigrationParseResult.Failure(OtpAuthError.MALFORMED)
        // Base64 '+' must not become a space here.
        val base64 = OtpAuthUriParser.percentDecode(encoded, plusAsSpace = false)
            ?: return MigrationParseResult.Failure(OtpAuthError.MALFORMED)
        val bytes = decodeBase64(base64) ?: return MigrationParseResult.Failure(OtpAuthError.MALFORMED)
        if (bytes.isEmpty()) return MigrationParseResult.Failure(OtpAuthError.MALFORMED)
        return try {
            val batch = readPayload(bytes)
            if (batch.accounts.isEmpty() && batch.skipped == 0) {
                MigrationParseResult.Failure(OtpAuthError.MALFORMED)
            } else {
                MigrationParseResult.Success(batch)
            }
        } catch (e: IllegalArgumentException) {
            MigrationParseResult.Failure(OtpAuthError.MALFORMED)
        } finally {
            bytes.fill(0)
        }
    }

    private fun decodeBase64(value: String): ByteArray? {
        val clean = value.trim().replace(" ", "+")
        return try {
            Base64.getDecoder().decode(clean)
        } catch (e: IllegalArgumentException) {
            try {
                Base64.getUrlDecoder().decode(clean)
            } catch (e2: IllegalArgumentException) {
                null
            }
        }
    }

    private fun readPayload(bytes: ByteArray): MigrationBatch {
        val reader = ProtoReader(bytes)
        val accounts = ArrayList<OtpAuthData>()
        var skipped = 0
        var batchSize = 1
        var batchIndex = 0
        while (reader.hasMore()) {
            val (field, wireType) = reader.readTag()
            when {
                field == 1 && wireType == ProtoReader.LENGTH_DELIMITED -> {
                    val message = reader.readBytes()
                    try {
                        val account = readOtpParameters(message)
                        if (account == null) skipped++ else accounts += account
                    } finally {
                        message.fill(0)
                    }
                    require(accounts.size + skipped <= MAX_ACCOUNTS) { "Too many accounts" }
                }
                field == 3 && wireType == ProtoReader.VARINT -> batchSize = reader.readVarint().toInt().coerceAtLeast(1)
                field == 4 && wireType == ProtoReader.VARINT -> batchIndex = reader.readVarint().toInt().coerceAtLeast(0)
                else -> reader.skip(wireType)
            }
        }
        return MigrationBatch(accounts, skipped, batchIndex, batchSize)
    }

    /** Returns null for unsupported or invalid entries. */
    private fun readOtpParameters(bytes: ByteArray): OtpAuthData? {
        val reader = ProtoReader(bytes)
        var secret: ByteArray? = null
        var name = ""
        var issuer = ""
        var algorithm = 1
        var digits = 1
        var type = 2
        var counter = 0L
        while (reader.hasMore()) {
            val (field, wireType) = reader.readTag()
            when {
                field == 1 && wireType == ProtoReader.LENGTH_DELIMITED -> secret = reader.readBytes()
                field == 2 && wireType == ProtoReader.LENGTH_DELIMITED -> name = reader.readString()
                field == 3 && wireType == ProtoReader.LENGTH_DELIMITED -> issuer = reader.readString()
                field == 4 && wireType == ProtoReader.VARINT -> algorithm = reader.readVarint().toInt()
                field == 5 && wireType == ProtoReader.VARINT -> digits = reader.readVarint().toInt()
                field == 6 && wireType == ProtoReader.VARINT -> type = reader.readVarint().toInt()
                field == 7 && wireType == ProtoReader.VARINT -> counter = reader.readVarint()
                else -> reader.skip(wireType)
            }
        }
        val key = secret ?: return null
        val otpAlgorithm = when (algorithm) {
            0, 1 -> OtpAlgorithm.SHA1
            2 -> OtpAlgorithm.SHA256
            3 -> OtpAlgorithm.SHA512
            else -> null // 4 = MD5 is not supported.
        }
        val otpDigits = when (digits) {
            0, 1 -> 6
            2 -> 8
            else -> null
        }
        val otpType = when (type) {
            1 -> OtpType.HOTP
            0, 2 -> OtpType.TOTP
            else -> null
        }
        if (otpAlgorithm == null || otpDigits == null || otpType == null || counter < 0 ||
            key.size !in OtpLimits.MIN_SECRET_BYTES..OtpLimits.MAX_SECRET_BYTES
        ) {
            key.fill(0)
            return null
        }
        // The name is often "Issuer:account"; the issuer field wins when present.
        val cleanName = name.filterNot { it.isISOControl() }.trim()
        val colon = cleanName.indexOf(':')
        val accountName = if (colon >= 0) cleanName.substring(colon + 1).trim() else cleanName
        val resolvedIssuer = issuer.filterNot { it.isISOControl() }.trim()
            .ifEmpty { if (colon >= 0) cleanName.substring(0, colon).trim() else "" }
        if (resolvedIssuer.isEmpty() && accountName.isEmpty()) {
            key.fill(0)
            return null
        }
        return OtpAuthData(
            type = otpType,
            issuer = resolvedIssuer.take(OtpLimits.MAX_LABEL_LENGTH),
            accountName = accountName.take(OtpLimits.MAX_LABEL_LENGTH),
            secret = key,
            algorithm = otpAlgorithm,
            digits = otpDigits,
            periodSeconds = OtpLimits.DEFAULT_PERIOD_SECONDS,
            counter = counter,
        )
    }

    /** Minimal protocol-buffer wire-format reader with bounds checks. */
    private class ProtoReader(private val data: ByteArray) {
        private var position = 0

        fun hasMore() = position < data.size

        fun readTag(): Pair<Int, Int> {
            val tag = readVarint()
            require(tag > 0) { "Invalid tag" }
            return (tag ushr 3).toInt() to (tag and 0x7).toInt()
        }

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                require(position < data.size) { "Truncated varint" }
                val b = data[position++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            throw IllegalArgumentException("Varint too long")
        }

        fun readBytes(): ByteArray {
            val length = readVarint()
            require(length >= 0 && length <= data.size - position) { "Invalid length" }
            val out = data.copyOfRange(position, position + length.toInt())
            position += length.toInt()
            return out
        }

        fun readString(): String {
            val bytes = readBytes()
            return String(bytes, Charsets.UTF_8).also { bytes.fill(0) }
        }

        fun skip(wireType: Int) {
            when (wireType) {
                VARINT -> readVarint()
                FIXED64 -> advance(8)
                LENGTH_DELIMITED -> readBytes().fill(0)
                FIXED32 -> advance(4)
                else -> throw IllegalArgumentException("Unsupported wire type")
            }
        }

        private fun advance(count: Int) {
            require(count <= data.size - position) { "Truncated field" }
            position += count
        }

        companion object {
            const val VARINT = 0
            const val FIXED64 = 1
            const val LENGTH_DELIMITED = 2
            const val FIXED32 = 5
        }
    }
}
