package com.example.authenticator.core.crypto

import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The transfer format is a protocol buffer. These tests build payloads with a tiny encoder
 * that follows the published schema, so the parser is checked against the format
 * definition rather than against itself.
 */
class GoogleAuthMigrationParserTest {

    private class Proto {
        private val out = ByteArrayOutputStream()
        fun varint(field: Int, value: Long) = apply { tag(field, 0); rawVarint(value) }
        fun bytes(field: Int, value: ByteArray) = apply { tag(field, 2); rawVarint(value.size.toLong()); out.write(value) }
        fun string(field: Int, value: String) = bytes(field, value.toByteArray())
        fun message(field: Int, value: Proto) = bytes(field, value.build())
        fun build(): ByteArray = out.toByteArray()
        private fun tag(field: Int, wire: Int) = rawVarint(((field shl 3) or wire).toLong())
        private fun rawVarint(v: Long) {
            var value = v
            while (true) {
                if (value and 0x7F.inv().toLong() == 0L) {
                    out.write(value.toInt())
                    return
                }
                out.write(((value and 0x7F) or 0x80).toInt())
                value = value ushr 7
            }
        }
    }

    private val secretA = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
    private val secretB = "12345678901234567890".toByteArray()

    private fun otp(secret: ByteArray, name: String, issuer: String, algorithm: Int = 1, digits: Int = 1, type: Int = 2, counter: Long = 0) =
        Proto().bytes(1, secret).string(2, name).string(3, issuer).varint(4, algorithm.toLong()).varint(5, digits.toLong())
            .varint(6, type.toLong()).varint(7, counter)

    private fun uri(payload: Proto, urlEncode: Boolean = true): String {
        val b64 = Base64.getEncoder().encodeToString(payload.build())
        return "otpauth-migration://offline?data=" + if (urlEncode) URLEncoder.encode(b64, "UTF-8") else b64
    }

    private fun success(raw: String) = (GoogleAuthMigrationParser.parse(raw) as MigrationParseResult.Success).batch

    @Test
    fun parsesMultipleAccountsWithAllParameters() {
        val payload = Proto()
            .message(1, otp(secretA, "alice@example.com", "Example"))
            .message(1, otp(secretB, "Bank:bob", "", algorithm = 2, digits = 2, type = 1, counter = 42))
            .varint(2, 1).varint(3, 2).varint(4, 0).varint(5, 123456)
        val batch = success(uri(payload))
        assertEquals(2, batch.accounts.size)
        assertEquals(0, batch.skipped)
        assertEquals(0, batch.batchIndex)
        assertEquals(2, batch.batchSize)

        val a = batch.accounts[0]
        assertEquals("Example", a.issuer)
        assertEquals("alice@example.com", a.accountName)
        assertArrayEquals(secretA, a.secret)
        assertEquals(OtpType.TOTP, a.type)
        assertEquals(OtpAlgorithm.SHA1, a.algorithm)
        assertEquals(6, a.digits)
        assertEquals(30, a.periodSeconds)

        val b = batch.accounts[1]
        assertEquals("Bank", b.issuer) // taken from "Issuer:account" when the issuer field is empty
        assertEquals("bob", b.accountName)
        assertEquals(OtpType.HOTP, b.type)
        assertEquals(OtpAlgorithm.SHA256, b.algorithm)
        assertEquals(8, b.digits)
        assertEquals(42L, b.counter)
        // Codes from imported secrets match the RFC engine.
        assertEquals("287082", HotpGenerator.generate(secretB, 1, 6, OtpAlgorithm.SHA1))
    }

    @Test
    fun acceptsUnencodedBase64WithPlusAndSlash() {
        // Choose a payload whose base64 contains '+' or '/' characters.
        val payload = Proto().message(1, otp(ByteArray(20) { (it * 37 + 251).toByte() }, "x", "Plus"))
        val raw = uri(payload, urlEncode = false)
        val batch = success(raw)
        assertEquals("Plus", batch.accounts.single().issuer)
    }

    @Test
    fun unsupportedEntriesAreSkippedNotHalfImported() {
        val payload = Proto()
            .message(1, otp(secretA, "md5", "Legacy", algorithm = 4))
            .message(1, otp(ByteArray(4), "short", "TooShort"))
            .message(1, otp(secretA, "seven", "Odd", digits = 3))
            .message(1, otp(secretB, "good", "Good"))
        val batch = success(uri(payload))
        assertEquals(listOf("Good"), batch.accounts.map { it.issuer })
        assertEquals(3, batch.skipped)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val payload = Proto()
            .message(1, otp(secretA, "a", "A").varint(99, 7).string(100, "future"))
            .string(42, "unknown top-level field")
        assertEquals("A", success(uri(payload)).accounts.single().issuer)
    }

    @Test
    fun malformedPayloadsAreRejected() {
        val bad = listOf(
            "otpauth-migration://offline",
            "otpauth-migration://offline?data=",
            "otpauth-migration://offline?data=%%%",
            "otpauth-migration://offline?data=!!!notbase64",
            "otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(byteArrayOf(0x0A, 0x7F)), // length past end
            "otpauth-migration://offline?data=" + Base64.getEncoder().encodeToString(byteArrayOf(0x08, 0xFF.toByte())), // truncated varint
        )
        for (raw in bad) {
            assertTrue(raw, GoogleAuthMigrationParser.parse(raw) is MigrationParseResult.Failure)
        }
        assertTrue(GoogleAuthMigrationParser.parse("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP") is MigrationParseResult.Failure)
    }

    @Test
    fun recognisesTheScheme() {
        assertTrue(GoogleAuthMigrationParser.isMigrationUri("OTPAUTH-MIGRATION://offline?data=abc"))
        assertTrue(!GoogleAuthMigrationParser.isMigrationUri("otpauth://totp/x"))
    }
}
