package com.example.authenticator.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordGeneratorTest {

    @Test
    fun containsEveryCharacterClass() {
        repeat(200) {
            val password = PasswordGenerator.generate(length = 12)
            assertEquals(12, password.length)
            assertTrue(password.any(Char::isLowerCase))
            assertTrue(password.any(Char::isUpperCase))
            assertTrue(password.any(Char::isDigit))
            assertTrue(password.any { !it.isLetterOrDigit() })
        }
    }

    @Test
    fun withoutSymbols() {
        repeat(50) { assertTrue(PasswordGenerator.generate(16, symbols = false).all(Char::isLetterOrDigit)) }
    }

    @Test
    fun outputsAreUnique() {
        val set = (1..1000).map { PasswordGenerator.generate() }.toSet()
        assertEquals(1000, set.size)
    }

    @Test
    fun avoidsAmbiguousCharacters() {
        repeat(200) { assertTrue(PasswordGenerator.generate(64).none { it in "0O1lI" }) }
    }

    @Test
    fun rejectsUnsafeLengths() {
        assertThrows(IllegalArgumentException::class.java) { PasswordGenerator.generate(7) }
        assertThrows(IllegalArgumentException::class.java) { PasswordGenerator.generate(129) }
    }
}
