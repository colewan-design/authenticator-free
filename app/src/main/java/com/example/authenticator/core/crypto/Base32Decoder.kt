package com.example.authenticator.core.crypto

/** Thrown when a string is not valid RFC 4648 Base32. The message never contains the input. */
class InvalidBase32Exception(message: String) : IllegalArgumentException(message)

/**
 * RFC 4648 §6 Base32 codec (alphabet `A–Z2–7`).
 *
 * Decoding is case-insensitive, ignores whitespace and hyphens (commonly used to
 * group setup keys for readability) and accepts input with or without `=` padding.
 * Any other character is rejected. Trailing bits that do not form a whole byte are
 * discarded, which matches the behaviour of widely used authenticators for keys
 * whose length is not a multiple of eight characters.
 */
object Base32Decoder {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    private val DECODE_TABLE = IntArray(128) { -1 }.also { table ->
        ALPHABET.forEachIndexed { index, c ->
            table[c.code] = index
            table[c.lowercaseChar().code] = index
        }
    }

    /** Removes grouping characters and upper-cases the key. */
    fun normalize(input: CharSequence): String = buildString(input.length) {
        for (c in input) {
            if (c.isWhitespace() || c == '-') continue
            append(c.uppercaseChar())
        }
    }

    fun isValid(input: CharSequence): Boolean = try {
        decode(input).fill(0)
        true
    } catch (_: InvalidBase32Exception) {
        false
    }

    /**
     * Decodes [input]. The returned array belongs to the caller, who should wipe it
     * with `fill(0)` once it is no longer needed.
     */
    fun decode(input: CharSequence): ByteArray {
        val clean = normalize(input)
        var end = clean.length
        while (end > 0 && clean[end - 1] == '=') end--
        val paddingCount = clean.length - end
        if (paddingCount > 0) {
            if (clean.length % 8 != 0 || paddingCount > 6) {
                throw InvalidBase32Exception("Invalid Base32 padding")
            }
        }

        val output = ByteArray(end * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        var index = 0
        for (i in 0 until end) {
            val c = clean[i]
            val value = if (c.code < 128) DECODE_TABLE[c.code] else -1
            if (value < 0) {
                output.fill(0)
                throw InvalidBase32Exception("Invalid Base32 character at position $i")
            }
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                output[index++] = (buffer shr bitsLeft).toByte()
                buffer = buffer and ((1 shl bitsLeft) - 1)
            }
        }
        buffer = 0
        return output
    }

    /** Encodes [data] as upper-case Base32, optionally padded to a multiple of 8 characters. */
    fun encode(data: ByteArray, padding: Boolean = false): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder((data.size * 8 + 4) / 5 + 8)
        var buffer = 0
        var bitsLeft = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                bitsLeft -= 5
                out.append(ALPHABET[(buffer shr bitsLeft) and 0x1F])
            }
            buffer = buffer and ((1 shl bitsLeft) - 1)
        }
        if (bitsLeft > 0) {
            out.append(ALPHABET[(buffer shl (5 - bitsLeft)) and 0x1F])
        }
        if (padding) {
            while (out.length % 8 != 0) out.append('=')
        }
        return out.toString()
    }
}
