package com.example.authenticator.core.crypto

import java.security.SecureRandom

/** "Generate Password" from the reference form. Uses SecureRandom; never logs output. */
object PasswordGenerator {
    private const val LOWER = "abcdefghijkmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val DIGITS = "23456789"
    private const val SYMBOLS = "!@#$%^&*-_=+?"

    fun generate(length: Int = 20, symbols: Boolean = true, random: SecureRandom = SecureRandom()): String {
        require(length in 8..128) { "Length must be 8–128" }
        val sets = buildList {
            add(LOWER)
            add(UPPER)
            add(DIGITS)
            if (symbols) add(SYMBOLS)
        }
        val all = sets.joinToString("")
        val chars = CharArray(length)
        // One character from each set, then the rest from the full alphabet.
        sets.forEachIndexed { i, set -> chars[i] = set[random.nextInt(set.length)] }
        for (i in sets.size until length) chars[i] = all[random.nextInt(all.length)]
        // Fisher–Yates shuffle so the guaranteed characters are not always first.
        for (i in chars.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars).also { chars.fill('\u0000') }
    }
}
