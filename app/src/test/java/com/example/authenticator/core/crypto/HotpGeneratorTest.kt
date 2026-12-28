package com.example.authenticator.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HotpGeneratorTest {

    private val rfcSecret = "12345678901234567890".toByteArray(Charsets.US_ASCII)

    /** RFC 4226 Appendix D — HOTP values for counters 0..9. */
    @Test
    fun rfc4226TestVectors() {
        val expected = listOf(
            "755224", "287082", "359152", "969429", "338314",
            "254676", "287922", "162583", "399871", "520489",
        )
        expected.forEachIndexed { counter, code ->
            assertEquals("counter $counter", code, HotpGenerator.generate(rfcSecret, counter.toLong(), 6, OtpAlgorithm.SHA1))
        }
    }

    /** RFC 4226 Appendix D intermediate values: truncated decimal before modulo. */
    @Test
    fun dynamicTruncationMatchesRfcIntermediateValues() {
        // Counter 0 → HMAC 'cc93cf18508d94934c64b65d8ba7667fb7cde4b0', truncated 0x4c93cf18 = 1284755224.
        val hash = hex("cc93cf18508d94934c64b65d8ba7667fb7cde4b0")
        assertEquals("755224", HotpGenerator.truncate(hash, 6))
        assertEquals("84755224", HotpGenerator.truncate(hash, 8))
    }

    @Test
    fun sha256AndSha512MatchIndependentReference() {
        // Reference values computed with Python's hmac/hashlib (independent implementation).
        val seed32 = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)
        val seed64 = ("1234567890".repeat(6) + "1234").toByteArray(Charsets.US_ASCII)
        assertEquals(listOf("920136", "119246", "882438"), (0L..2L).map { HotpGenerator.generate(seed32, it, 6, OtpAlgorithm.SHA256) })
        assertEquals(listOf("53550594", "90693936", "68765371"), (0L..2L).map { HotpGenerator.generate(seed64, it, 8, OtpAlgorithm.SHA512) })
    }

    @Test
    fun codesAreAlwaysZeroPaddedToRequestedLength() {
        for (counter in 0L until 2_000L) {
            assertEquals(6, HotpGenerator.generate(rfcSecret, counter, 6).length)
            assertEquals(8, HotpGenerator.generate(rfcSecret, counter, 8).length)
        }
    }

    @Test
    fun supportsFull64BitCounters() {
        val large = HotpGenerator.generate(rfcSecret, Long.MAX_VALUE, 6)
        assertEquals(6, large.length)
        // Counter bytes above 32 bits must influence the result.
        val a = HotpGenerator.generate(rfcSecret, 1L shl 40, 6)
        val b = HotpGenerator.generate(rfcSecret, 0L, 6)
        assert(a != b)
    }

    @Test
    fun rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(ByteArray(0), 0, 6) }
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(rfcSecret, -1, 6) }
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(rfcSecret, 0, 5) }
        assertThrows(IllegalArgumentException::class.java) { HotpGenerator.generate(rfcSecret, 0, 9) }
    }

    @Test
    fun doesNotModifyTheCallersSecret() {
        val copy = rfcSecret.copyOf()
        HotpGenerator.generate(copy, 1, 6)
        assert(copy.contentEquals(rfcSecret))
    }

    private fun hex(value: String): ByteArray = ByteArray(value.length / 2) { i ->
        value.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}
