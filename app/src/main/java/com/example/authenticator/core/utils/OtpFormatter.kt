package com.example.authenticator.core.utils

/** Display helpers for OTP codes. */
object OtpFormatter {
    /** Groups a code for readability: `123456` → `123 456`, `12345678` → `1234 5678`. */
    fun group(code: String): String = when (code.length) {
        6 -> "${code.substring(0, 3)} ${code.substring(3)}"
        8 -> "${code.substring(0, 4)} ${code.substring(4)}"
        else -> code
    }

    /** Placeholder with the right length, shown while codes are hidden or unavailable. */
    fun placeholder(digits: Int): String = group("•".repeat(digits))
}
