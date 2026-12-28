package com.example.authenticator.core.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * RFC 4226 HMAC-based one-time password generator.
 *
 * Uses the platform's `javax.crypto.Mac` implementation. The engine has no Android
 * dependency and is unit-tested against the official RFC vectors.
 */
object HotpGenerator {
    private val POWERS_OF_TEN = intArrayOf(
        1, 10, 100, 1_000, 10_000, 100_000, 1_000_000, 10_000_000, 100_000_000, 1_000_000_000,
    )

    /**
     * Returns the OTP for [counter] as a zero-padded string of [digits] characters.
     *
     * @param secret raw shared secret (not Base32). Not modified or retained.
     * @param counter 64-bit moving factor; must be non-negative.
     */
    fun generate(
        secret: ByteArray,
        counter: Long,
        digits: Int = OtpLimits.DEFAULT_DIGITS,
        algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    ): String {
        require(secret.isNotEmpty()) { "Secret must not be empty" }
        require(counter >= 0) { "Counter must not be negative" }
        require(digits in 6..8) { "Digits must be between 6 and 8" }

        val message = ByteArray(8)
        var value = counter
        for (i in 7 downTo 0) {
            message[i] = (value and 0xFF).toByte()
            value = value ushr 8
        }

        val mac = Mac.getInstance(algorithm.macName)
        mac.init(SecretKeySpec(secret, algorithm.macName))
        val hash = mac.doFinal(message)
        try {
            return truncate(hash, digits)
        } finally {
            hash.fill(0)
            message.fill(0)
        }
    }

    /** RFC 4226 §5.3 dynamic truncation. */
    internal fun truncate(hash: ByteArray, digits: Int): String {
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % POWERS_OF_TEN[digits]
        return otp.toString().padStart(digits, '0')
    }
}
