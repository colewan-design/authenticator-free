package com.example.authenticator.core.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TotpGeneratorTest {

    private val sha1Seed = "12345678901234567890".toByteArray(Charsets.US_ASCII)
    private val sha256Seed = "12345678901234567890123456789012".toByteArray(Charsets.US_ASCII)
    private val sha512Seed = ("1234567890".repeat(6) + "1234").toByteArray(Charsets.US_ASCII)

    private fun seed(algorithm: OtpAlgorithm) = when (algorithm) {
        OtpAlgorithm.SHA1 -> sha1Seed
        OtpAlgorithm.SHA256 -> sha256Seed
        OtpAlgorithm.SHA512 -> sha512Seed
    }

    /** RFC 6238 Appendix B — all 18 published test vectors (8 digits, 30 s step). */
    @Test
    fun rfc6238TestVectors() {
        data class Vector(val time: Long, val algorithm: OtpAlgorithm, val code: String)
        val vectors = listOf(
            Vector(59, OtpAlgorithm.SHA1, "94287082"),
            Vector(59, OtpAlgorithm.SHA256, "46119246"),
            Vector(59, OtpAlgorithm.SHA512, "90693936"),
            Vector(1111111109, OtpAlgorithm.SHA1, "07081804"),
            Vector(1111111109, OtpAlgorithm.SHA256, "68084774"),
            Vector(1111111109, OtpAlgorithm.SHA512, "25091201"),
            Vector(1111111111, OtpAlgorithm.SHA1, "14050471"),
            Vector(1111111111, OtpAlgorithm.SHA256, "67062674"),
            Vector(1111111111, OtpAlgorithm.SHA512, "99943326"),
            Vector(1234567890, OtpAlgorithm.SHA1, "89005924"),
            Vector(1234567890, OtpAlgorithm.SHA256, "91819424"),
            Vector(1234567890, OtpAlgorithm.SHA512, "93441116"),
            Vector(2000000000, OtpAlgorithm.SHA1, "69279037"),
            Vector(2000000000, OtpAlgorithm.SHA256, "90698825"),
            Vector(2000000000, OtpAlgorithm.SHA512, "38618901"),
            Vector(20000000000, OtpAlgorithm.SHA1, "65353130"),
            Vector(20000000000, OtpAlgorithm.SHA256, "77737706"),
            Vector(20000000000, OtpAlgorithm.SHA512, "47863826"),
        )
        for (v in vectors) {
            assertEquals(
                "T=${v.time} ${v.algorithm}",
                v.code,
                TotpGenerator.generate(seed(v.algorithm), v.time, 30, 8, v.algorithm),
            )
        }
    }

    @Test
    fun rfc6238TimeStepValues() {
        assertEquals(1L, TotpGenerator.timeStep(59, 30))
        assertEquals(0x23523ECL, TotpGenerator.timeStep(1111111109, 30))
        assertEquals(0x23523EDL, TotpGenerator.timeStep(1111111111, 30))
        assertEquals(0x273EF07L, TotpGenerator.timeStep(1234567890, 30))
        assertEquals(0x3F940AAL, TotpGenerator.timeStep(2000000000, 30))
        assertEquals(0x27BC86AAL, TotpGenerator.timeStep(20000000000, 30))
    }

    @Test
    fun preservesLeadingZeroes() {
        // RFC vector 07081804 truncated to 6 digits keeps its leading zero.
        assertEquals("081804", TotpGenerator.generate(sha1Seed, 1111111109, 30, 6, OtpAlgorithm.SHA1))
        // Independent reference (Python hmac): a 6-digit code starting with "00".
        val key = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
        assertEquals("003094", TotpGenerator.generate(key, 1700001680, 30, 6, OtpAlgorithm.SHA1))
    }

    @Test
    fun intervalBoundaries() {
        val key = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
        // 1700000010 is a multiple of 30: the code changes exactly there.
        val before = TotpGenerator.generate(key, 1700000009)
        val atBoundary = TotpGenerator.generate(key, 1700000010)
        val endOfStep = TotpGenerator.generate(key, 1700000039)
        val nextStep = TotpGenerator.generate(key, 1700000040)
        assertNotEquals(before, atBoundary)
        assertEquals(atBoundary, endOfStep)
        assertNotEquals(endOfStep, nextStep)
        // Independent reference values.
        assertEquals("324550", TotpGenerator.generate(key, 1700000000))
        assertEquals("367665", TotpGenerator.generate(key, 1700000029))
        assertEquals("367665", TotpGenerator.generate(key, 1700000030))
    }

    @Test
    fun remainingTimeAtBoundaries() {
        assertEquals(30, TotpGenerator.secondsRemaining(1_700_000_010_000L, 30))
        assertEquals(30_000L, TotpGenerator.millisRemaining(1_700_000_010_000L, 30))
        assertEquals(1, TotpGenerator.secondsRemaining(1_700_000_039_999L, 30))
        assertEquals(1L, TotpGenerator.millisRemaining(1_700_000_039_999L, 30))
        assertEquals(5, TotpGenerator.secondsRemaining(1_700_000_035_000L, 30))
        assertEquals(1_700_000_040_000L, TotpGenerator.nextBoundaryMillis(1_700_000_012_345L, 30))
        assertEquals(60, TotpGenerator.secondsRemaining(1_700_000_040_000L, 60))
    }

    @Test
    fun timestampsBeyond2038() {
        // 2038-01-19T03:14:08Z overflows a signed 32-bit time_t.
        val y2038 = 2_147_483_648L
        assertEquals(y2038 / 30, TotpGenerator.timeStep(y2038, 30))
        assertEquals(8, TotpGenerator.generate(sha1Seed, y2038, 30, 8).length)
        // Independent references for 2030, 2100 and 2286.
        assertEquals(
            "86922148",
            TotpGenerator.generate(Base32Decoder.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"), 1893456000, 30, 8, OtpAlgorithm.SHA256),
        )
        assertEquals(
            "024217",
            TotpGenerator.generate(Base32Decoder.decode("KRSXG5CTMVRXEZLUKN2XAZLSKNSWG4TFOQ"), 4102444800, 60, 6, OtpAlgorithm.SHA512),
        )
        assertEquals(
            "76154433",
            TotpGenerator.generate(Base32Decoder.decode("MFRGGZDFMZTWQ2LKNNWG23TPOBYXE43UOV3HO6DZPI"), 9999999999, 30, 8, OtpAlgorithm.SHA1),
        )
        assertEquals(
            "326656",
            TotpGenerator.generate(Base32Decoder.decode("ORSXG5BAONSWG4TFOQQGM33SEB2W43DUEBTW65LTEE"), 1234567890123, 30, 6, OtpAlgorithm.SHA256),
        )
    }

    @Test
    fun millisecondEntryPointMatchesSeconds() {
        assertEquals(
            TotpGenerator.generate(sha1Seed, 1234567890, 30, 8),
            TotpGenerator.generateAtMillis(sha1Seed, 1_234_567_890_999L, 30, 8),
        )
    }

    @Test
    fun customPeriods() {
        assertEquals(TotpGenerator.timeStep(119, 60), 1L)
        assertEquals(TotpGenerator.timeStep(120, 60), 2L)
        assertEquals(TotpGenerator.timeStep(14, 15), 0L)
    }

    @Test
    fun rejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) { TotpGenerator.timeStep(-1, 30) }
        assertThrows(IllegalArgumentException::class.java) { TotpGenerator.timeStep(0, 0) }
        assertThrows(IllegalArgumentException::class.java) { TotpGenerator.secondsRemaining(0, 0) }
    }
}
