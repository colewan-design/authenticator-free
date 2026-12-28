package com.example.authenticator.core.crypto

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Parsed provisioning data from an `otpauth://` URI.
 *
 * [secret] holds raw key bytes. Call [wipe] as soon as the data has been persisted or
 * discarded.
 */
class OtpAuthData(
    val type: OtpType,
    val issuer: String,
    val accountName: String,
    val secret: ByteArray,
    val algorithm: OtpAlgorithm,
    val digits: Int,
    val periodSeconds: Int,
    val counter: Long,
) {
    fun wipe() = secret.fill(0)

    override fun toString(): String =
        "OtpAuthData(type=$type, issuer=$issuer, accountName=$accountName, secret=<redacted>, " +
            "algorithm=$algorithm, digits=$digits, period=$periodSeconds, counter=$counter)"
}

/** Reasons a QR payload or URI is rejected. Messages are safe to show and never echo the payload. */
enum class OtpAuthError(val message: String) {
    EMPTY("The code is empty."),
    TOO_LONG("The code is too long to be a valid setup code."),
    NOT_OTPAUTH("This QR code is not an authenticator setup code."),
    MIGRATION_UNSUPPORTED("Account-transfer (migration) QR codes from other apps are not supported. Add each account with its own setup QR code or key."),
    UNSUPPORTED_TYPE("Only TOTP and HOTP setup codes are supported."),
    MALFORMED("The setup code is malformed."),
    INVALID_LABEL("The setup code does not name an account or issuer."),
    MISSING_SECRET("The setup code does not contain a secret key."),
    INVALID_SECRET("The secret key is not valid Base32."),
    SECRET_TOO_SHORT("The secret key is too short to be secure."),
    SECRET_TOO_LONG("The secret key is too long."),
    UNSUPPORTED_ALGORITHM("The hash algorithm is not supported. Use SHA1, SHA256 or SHA512."),
    UNSUPPORTED_DIGITS("Only 6- and 8-digit codes are supported."),
    INVALID_PERIOD("The time interval is not supported."),
    INVALID_COUNTER("The counter value is invalid."),
}

sealed interface OtpAuthParseResult {
    data class Success(val data: OtpAuthData) : OtpAuthParseResult
    data class Failure(val error: OtpAuthError) : OtpAuthParseResult
}

/**
 * Parser and builder for the de-facto standard Key URI format:
 * `otpauth://TYPE/LABEL?secret=SECRET&issuer=ISSUER&algorithm=SHA1&digits=6&period=30`.
 *
 * The parser is deliberately strict about values that affect code generation and
 * rejects proprietary formats instead of guessing. The `image` parameter is ignored
 * so the app never fetches remote resources.
 */
object OtpAuthUriParser {
    const val MAX_URI_LENGTH = 4096
    private const val SCHEME = "otpauth://"
    private const val MIGRATION_SCHEME = "otpauth-migration://"

    fun parse(raw: String): OtpAuthParseResult {
        val input = raw.trim()
        if (input.isEmpty()) return fail(OtpAuthError.EMPTY)
        if (input.length > MAX_URI_LENGTH) return fail(OtpAuthError.TOO_LONG)
        if (input.startsWith(MIGRATION_SCHEME, ignoreCase = true)) {
            return fail(OtpAuthError.MIGRATION_UNSUPPORTED)
        }
        if (!input.startsWith(SCHEME, ignoreCase = true)) return fail(OtpAuthError.NOT_OTPAUTH)

        val withoutFragment = input.substring(SCHEME.length).substringBefore('#')
        val slash = withoutFragment.indexOf('/')
        if (slash <= 0) return fail(OtpAuthError.MALFORMED)
        val type = when (withoutFragment.substring(0, slash).lowercase()) {
            "totp" -> OtpType.TOTP
            "hotp" -> OtpType.HOTP
            else -> return fail(OtpAuthError.UNSUPPORTED_TYPE)
        }

        val rest = withoutFragment.substring(slash + 1)
        val encodedLabel = rest.substringBefore('?')
        val query = if (rest.contains('?')) rest.substringAfter('?') else ""

        val label = percentDecode(encodedLabel, plusAsSpace = false)
            ?: return fail(OtpAuthError.MALFORMED)
        val params = parseQuery(query) ?: return fail(OtpAuthError.MALFORMED)

        val labelIssuer: String?
        val accountName: String
        val colon = label.indexOf(':')
        if (colon >= 0) {
            labelIssuer = sanitize(label.substring(0, colon))
            accountName = sanitize(label.substring(colon + 1))
        } else {
            labelIssuer = null
            accountName = sanitize(label)
        }
        val issuer = params["issuer"]?.let(::sanitize)?.takeIf { it.isNotEmpty() }
            ?: labelIssuer.orEmpty()
        if (issuer.isEmpty() && accountName.isEmpty()) return fail(OtpAuthError.INVALID_LABEL)
        if (issuer.length > OtpLimits.MAX_LABEL_LENGTH || accountName.length > OtpLimits.MAX_LABEL_LENGTH) {
            return fail(OtpAuthError.INVALID_LABEL)
        }

        val algorithm = params["algorithm"]?.let { OtpAlgorithm.fromName(it) ?: return fail(OtpAuthError.UNSUPPORTED_ALGORITHM) }
            ?: OtpAlgorithm.SHA1

        val digits = params["digits"]?.let { it.trim().toIntOrNull() ?: return fail(OtpAuthError.UNSUPPORTED_DIGITS) }
            ?: OtpLimits.DEFAULT_DIGITS
        if (digits !in OtpLimits.SUPPORTED_DIGITS) return fail(OtpAuthError.UNSUPPORTED_DIGITS)

        val period = if (type == OtpType.TOTP) {
            params["period"]?.let { it.trim().toIntOrNull() ?: return fail(OtpAuthError.INVALID_PERIOD) }
                ?: OtpLimits.DEFAULT_PERIOD_SECONDS
        } else {
            OtpLimits.DEFAULT_PERIOD_SECONDS
        }
        if (period !in OtpLimits.MIN_PERIOD_SECONDS..OtpLimits.MAX_PERIOD_SECONDS) {
            return fail(OtpAuthError.INVALID_PERIOD)
        }

        val counter = if (type == OtpType.HOTP) {
            params["counter"]?.let { it.trim().toLongOrNull() ?: return fail(OtpAuthError.INVALID_COUNTER) } ?: 0L
        } else {
            0L
        }
        if (counter < 0) return fail(OtpAuthError.INVALID_COUNTER)

        val secretText = params["secret"]?.takeIf { it.isNotBlank() } ?: return fail(OtpAuthError.MISSING_SECRET)
        val secret = try {
            Base32Decoder.decode(secretText)
        } catch (_: InvalidBase32Exception) {
            return fail(OtpAuthError.INVALID_SECRET)
        }
        if (secret.size < OtpLimits.MIN_SECRET_BYTES) {
            secret.fill(0)
            return fail(OtpAuthError.SECRET_TOO_SHORT)
        }
        if (secret.size > OtpLimits.MAX_SECRET_BYTES) {
            secret.fill(0)
            return fail(OtpAuthError.SECRET_TOO_LONG)
        }

        return OtpAuthParseResult.Success(
            OtpAuthData(
                type = type,
                issuer = issuer,
                accountName = accountName,
                secret = secret,
                algorithm = algorithm,
                digits = digits,
                periodSeconds = period,
                counter = counter,
            ),
        )
    }

    /**
     * Builds a standard URI that other RFC-compatible authenticators can import.
     * The result contains the secret: treat it as sensitive.
     */
    fun build(
        type: OtpType,
        issuer: String,
        accountName: String,
        secret: ByteArray,
        algorithm: OtpAlgorithm,
        digits: Int,
        periodSeconds: Int,
        counter: Long,
    ): String {
        val label = if (issuer.isNotEmpty()) "${encode(issuer)}:${encode(accountName)}" else encode(accountName)
        return buildString {
            append(SCHEME)
            append(type.name.lowercase())
            append('/')
            append(label)
            append("?secret=").append(Base32Decoder.encode(secret))
            if (issuer.isNotEmpty()) append("&issuer=").append(encode(issuer))
            append("&algorithm=").append(algorithm.uriName)
            append("&digits=").append(digits)
            when (type) {
                OtpType.TOTP -> append("&period=").append(periodSeconds)
                OtpType.HOTP -> append("&counter=").append(counter)
            }
        }
    }

    private fun fail(error: OtpAuthError) = OtpAuthParseResult.Failure(error)

    /** Trims and removes control characters from user-visible labels. */
    private fun sanitize(value: String): String =
        value.filterNot { it.isISOControl() }.trim()

    private fun parseQuery(query: String): Map<String, String>? {
        if (query.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val eq = part.indexOf('=')
            val rawKey = if (eq >= 0) part.substring(0, eq) else part
            val rawValue = if (eq >= 0) part.substring(eq + 1) else ""
            val key = percentDecode(rawKey, plusAsSpace = true)?.lowercase() ?: return null
            val value = percentDecode(rawValue, plusAsSpace = true) ?: return null
            // The first occurrence wins; later duplicates cannot override the secret.
            result.putIfAbsent(key, value)
        }
        return result
    }

    /** Strict percent-decoding with UTF-8 validation. Returns null on malformed input. */
    internal fun percentDecode(value: String, plusAsSpace: Boolean): String? {
        if (value.indexOf('%') < 0 && !(plusAsSpace && value.indexOf('+') >= 0)) return value
        val bytes = ByteArrayOutputStream(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                c == '%' -> {
                    if (i + 2 >= value.length) return null
                    val hi = Character.digit(value[i + 1], 16)
                    val lo = Character.digit(value[i + 2], 16)
                    if (hi < 0 || lo < 0) return null
                    bytes.write((hi shl 4) or lo)
                    i += 3
                }
                c == '+' && plusAsSpace -> {
                    bytes.write(' '.code)
                    i++
                }
                else -> {
                    val encoded = c.toString().toByteArray(StandardCharsets.UTF_8)
                    bytes.write(encoded, 0, encoded.size)
                    i++
                }
            }
        }
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    /** RFC 3986 percent-encoding of everything except unreserved characters. */
    internal fun encode(value: String): String {
        val sb = StringBuilder()
        for (b in value.toByteArray(StandardCharsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '.' || ch == '_' || ch == '~') {
                sb.append(ch)
            } else {
                sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 0x0F])
            }
        }
        return sb.toString()
    }
}
