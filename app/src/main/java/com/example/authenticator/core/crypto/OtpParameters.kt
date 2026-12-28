package com.example.authenticator.core.crypto

/** One-time password family. */
enum class OtpType {
    /** RFC 6238 time-based one-time password. */
    TOTP,

    /** RFC 4226 counter-based one-time password. */
    HOTP,
    ;

    companion object {
        fun fromName(value: String): OtpType? =
            entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
    }
}

/** HMAC algorithms supported by the engine (RFC 6238 §1.2). */
enum class OtpAlgorithm(val macName: String, val uriName: String) {
    SHA1("HmacSHA1", "SHA1"),
    SHA256("HmacSHA256", "SHA256"),
    SHA512("HmacSHA512", "SHA512"),
    ;

    companion object {
        /** Accepts `SHA1`, `sha256`, `SHA-512`, ... Returns null for anything unsupported. */
        fun fromName(value: String): OtpAlgorithm? {
            val normalized = value.trim().replace("-", "").uppercase()
            return entries.firstOrNull { it.uriName == normalized }
        }
    }
}

/** Shared limits used by the parser, validators and the backup importer. */
object OtpLimits {
    const val DEFAULT_DIGITS = 6
    const val DEFAULT_PERIOD_SECONDS = 30
    val SUPPORTED_DIGITS: Set<Int> = setOf(6, 8)

    const val MIN_PERIOD_SECONDS = 5
    const val MAX_PERIOD_SECONDS = 300

    /** 80 bits — the shortest secret issued by mainstream services (16 Base32 characters). */
    const val MIN_SECRET_BYTES = 10

    /** Generous upper bound that still fits comfortably in a QR code. */
    const val MAX_SECRET_BYTES = 128

    const val MAX_LABEL_LENGTH = 256
}
