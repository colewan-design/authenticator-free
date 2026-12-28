package com.example.authenticator.core.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Base32DecoderTest {

    /** RFC 4648 §10 test vectors. */
    @Test
    fun rfc4648Vectors() {
        val vectors = mapOf(
            "" to "",
            "MY======" to "f",
            "MZXQ====" to "fo",
            "MZXW6===" to "foo",
            "MZXW6YQ=" to "foob",
            "MZXW6YTB" to "fooba",
            "MZXW6YTBOI======" to "foobar",
        )
        for ((encoded, plain) in vectors) {
            assertArrayEquals(encoded, plain.toByteArray(), Base32Decoder.decode(encoded))
            assertEquals(encoded, Base32Decoder.encode(plain.toByteArray(), padding = true))
        }
    }

    @Test
    fun paddingIsOptional() {
        assertArrayEquals("foobar".toByteArray(), Base32Decoder.decode("MZXW6YTBOI"))
        assertArrayEquals("f".toByteArray(), Base32Decoder.decode("MY"))
    }

    @Test
    fun isCaseInsensitiveAndIgnoresGrouping() {
        val expected = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
        assertArrayEquals(expected, Base32Decoder.decode("jbswy3dpehpk3pxp"))
        assertArrayEquals(expected, Base32Decoder.decode("JBSW Y3DP EHPK 3PXP"))
        assertArrayEquals(expected, Base32Decoder.decode("jbsw-y3dp-ehpk-3pxp"))
        assertArrayEquals(expected, Base32Decoder.decode("  JBSWY3DP\tEHPK3PXP\n"))
        assertArrayEquals("Hello!Þ­¾ï".toByteArray(Charsets.ISO_8859_1), expected)
    }

    @Test
    fun rejectsCharactersOutsideTheAlphabet() {
        for (bad in listOf("JBSWY3DP1", "JBSWY3DP0", "JBSWY3DP8", "JBSWY3DP9", "JBSW!3DP", "JBSWÿ3DP", "JB=SWY3DP")) {
            assertThrows(bad, InvalidBase32Exception::class.java) { Base32Decoder.decode(bad) }
            assertFalse(bad, Base32Decoder.isValid(bad))
        }
    }

    @Test
    fun rejectsMalformedPadding() {
        assertThrows(InvalidBase32Exception::class.java) { Base32Decoder.decode("MY=") }
        assertThrows(InvalidBase32Exception::class.java) { Base32Decoder.decode("M=======") }
        assertThrows(InvalidBase32Exception::class.java) { Base32Decoder.decode("=") }
    }

    @Test
    fun leniencyForNonCanonicalLengthsDiscardsPartialBits() {
        // 34 characters = 170 bits = 21 whole bytes + 2 discarded bits (as other authenticators do).
        val decoded = Base32Decoder.decode("KRSXG5CTMVRXEZLUKN2XAZLSKNSWG4TFOQ")
        assertEquals(21, decoded.size)
        assertTrue(Base32Decoder.isValid("KRSXG5CTMVRXEZLUKN2XAZLSKNSWG4TFOQ"))
    }

    @Test
    fun encodeDecodeRoundTripForAllLengths() {
        for (length in 0..64) {
            val data = ByteArray(length) { (it * 37 + length).toByte() }
            assertArrayEquals(data, Base32Decoder.decode(Base32Decoder.encode(data)))
            assertArrayEquals(data, Base32Decoder.decode(Base32Decoder.encode(data, padding = true)))
        }
    }

    @Test
    fun errorMessagesNeverContainTheInput() {
        val secretLike = "SECRETKEY1"
        val error = assertThrows(InvalidBase32Exception::class.java) { Base32Decoder.decode(secretLike) }
        assertFalse(error.message.orEmpty().contains(secretLike))
    }
}
