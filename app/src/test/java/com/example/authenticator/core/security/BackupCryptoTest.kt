package com.example.authenticator.core.security

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {

    private val crypto = BackupCrypto()
    private val password = "correct horse battery staple".toCharArray()
    private val payload = """{"hello":"world","secret":"JBSWY3DPEHPK3PXP"}""".toByteArray()

    /** Tests use the minimum accepted iteration count to stay fast; production uses 600,000. */
    private val iterations = BackupCrypto.MIN_ITERATIONS

    private fun encrypt() = crypto.encrypt(payload, password, iterations)

    @Test
    fun roundTrip() {
        val file = encrypt()
        assertArrayEquals(payload, crypto.decrypt(file, password))
    }

    @Test
    fun headerContainsVersionKdfParametersSaltAndNonce() {
        val file = encrypt()
        val header = crypto.parseHeader(file)
        assertEquals(BackupCrypto.FORMAT_VERSION, header.version)
        assertEquals(BackupCrypto.KDF_PBKDF2_HMAC_SHA256, header.kdf)
        assertEquals(iterations, header.iterations)
        assertEquals(BackupCrypto.SALT_BYTES, header.salt.size)
        assertEquals(BackupCrypto.NONCE_BYTES, header.nonce.size)
        assertArrayEquals(BackupCrypto.MAGIC, file.copyOf(4))
        // Plaintext must not appear in the file.
        assertFalse(String(file, Charsets.ISO_8859_1).contains("JBSWY3DPEHPK3PXP"))
    }

    @Test
    fun saltAndNonceAreRandomPerFile() {
        val a = crypto.parseHeader(encrypt())
        val b = crypto.parseHeader(encrypt())
        assertFalse(a.salt.contentEquals(b.salt))
        assertFalse(a.nonce.contentEquals(b.nonce))
    }

    @Test
    fun defaultIterationCountIs600k() {
        assertEquals(600_000, BackupCrypto.DEFAULT_ITERATIONS)
    }

    @Test
    fun incorrectPasswordIsRejected() {
        val file = encrypt()
        val error = assertThrows(BackupException::class.java) { crypto.decrypt(file, "wrong password!".toCharArray()) }
        assertEquals(BackupException.Reason.AUTHENTICATION_FAILED, error.reason)
    }

    @Test
    fun corruptedCiphertextIsRejected() {
        val file = encrypt()
        val headerLength = crypto.parseHeader(file).length
        for (index in listOf(headerLength, headerLength + 5, file.size - 1)) {
            val corrupted = file.copyOf().also { it[index] = (it[index].toInt() xor 0x01).toByte() }
            val error = assertThrows(BackupException::class.java) { crypto.decrypt(corrupted, password) }
            assertEquals(BackupException.Reason.AUTHENTICATION_FAILED, error.reason)
        }
    }

    @Test
    fun headerIsAuthenticated() {
        val file = encrypt()
        // Change the iteration count to another valid value: the KDF and the AAD both change.
        val tampered = file.copyOf()
        ByteBuffer.wrap(tampered).putInt(6, iterations + 1)
        assertEquals(BackupException.Reason.AUTHENTICATION_FAILED, assertThrows(BackupException::class.java) { crypto.decrypt(tampered, password) }.reason)

        // Flip a salt byte.
        val saltTampered = file.copyOf().also { it[11] = (it[11].toInt() xor 0x01).toByte() }
        assertEquals(BackupException.Reason.AUTHENTICATION_FAILED, assertThrows(BackupException::class.java) { crypto.decrypt(saltTampered, password) }.reason)

        // Flip a nonce byte.
        val nonceOffset = 11 + BackupCrypto.SALT_BYTES + 1
        val nonceTampered = file.copyOf().also { it[nonceOffset] = (it[nonceOffset].toInt() xor 0x01).toByte() }
        assertEquals(BackupException.Reason.AUTHENTICATION_FAILED, assertThrows(BackupException::class.java) { crypto.decrypt(nonceTampered, password) }.reason)
    }

    @Test
    fun unsupportedParametersAreRejectedBeforeKeyDerivation() {
        val file = encrypt()

        val huge = file.copyOf().also { ByteBuffer.wrap(it).putInt(6, Int.MAX_VALUE) }
        val started = System.nanoTime()
        assertEquals(BackupException.Reason.INVALID_PARAMETERS, assertThrows(BackupException::class.java) { crypto.decrypt(huge, password) }.reason)
        assertTrue("must fail fast without running the KDF", System.nanoTime() - started < 1_000_000_000L)

        val tiny = file.copyOf().also { ByteBuffer.wrap(it).putInt(6, 1_000) }
        assertEquals(BackupException.Reason.INVALID_PARAMETERS, assertThrows(BackupException::class.java) { crypto.decrypt(tiny, password) }.reason)

        val badKdf = file.copyOf().also { it[5] = 9 }
        assertEquals(BackupException.Reason.INVALID_PARAMETERS, assertThrows(BackupException::class.java) { crypto.decrypt(badKdf, password) }.reason)

        val badSalt = file.copyOf().also { it[10] = 4 }
        assertEquals(BackupException.Reason.INVALID_PARAMETERS, assertThrows(BackupException::class.java) { crypto.decrypt(badSalt, password) }.reason)

        val nonceLengthOffset = 11 + BackupCrypto.SALT_BYTES
        val badNonce = file.copyOf().also { it[nonceLengthOffset] = 16 }
        assertEquals(BackupException.Reason.INVALID_PARAMETERS, assertThrows(BackupException::class.java) { crypto.decrypt(badNonce, password) }.reason)
    }

    @Test
    fun notABackupFile() {
        assertEquals(BackupException.Reason.INVALID_FORMAT, assertThrows(BackupException::class.java) { crypto.decrypt(ByteArray(0), password) }.reason)
        assertEquals(BackupException.Reason.INVALID_FORMAT, assertThrows(BackupException::class.java) { crypto.decrypt("PK\u0003\u0004 a zip file, not a backup at all".toByteArray(), password) }.reason)
        val file = encrypt()
        val badMagic = file.copyOf().also { it[0] = 'X'.code.toByte() }
        assertEquals(BackupException.Reason.INVALID_FORMAT, assertThrows(BackupException::class.java) { crypto.decrypt(badMagic, password) }.reason)
    }

    @Test
    fun truncatedFilesAreRejected() {
        val file = encrypt()
        val headerLength = crypto.parseHeader(file).length
        for (length in listOf(4, 10, headerLength - 1, headerLength, headerLength + 8)) {
            val error = assertThrows(BackupException::class.java) { crypto.decrypt(file.copyOf(length), password) }
            assertTrue(
                "length $length gave ${error.reason}",
                error.reason == BackupException.Reason.INVALID_FORMAT || error.reason == BackupException.Reason.AUTHENTICATION_FAILED,
            )
        }
    }

    @Test
    fun newerFormatVersionIsReported() {
        val file = encrypt().also { it[4] = 2 }
        assertEquals(BackupException.Reason.UNSUPPORTED_VERSION, assertThrows(BackupException::class.java) { crypto.decrypt(file, password) }.reason)
    }

    @Test
    fun oversizedFilesAreRejected() {
        val big = ByteArray(BackupCrypto.MAX_FILE_BYTES + 1)
        assertEquals(BackupException.Reason.TOO_LARGE, assertThrows(BackupException::class.java) { crypto.decrypt(big, password) }.reason)
    }

    @Test
    fun weakParametersAreRefusedWhenExporting() {
        assertThrows(IllegalArgumentException::class.java) { crypto.encrypt(payload, "short".toCharArray(), iterations) }
        assertThrows(IllegalArgumentException::class.java) { crypto.encrypt(payload, password, 10) }
    }

    @Test
    fun automaticBackupsWrittenWithTheDerivedKeyOpenWithThePassword() {
        val salt = crypto.newSalt()
        val key = crypto.deriveKey(password, salt, iterations)
        val first = crypto.encryptWithKey(payload, key, salt, iterations)
        val second = crypto.encryptWithKey(payload, key, salt, iterations)
        assertArrayEquals(payload, crypto.decrypt(first, password))
        assertArrayEquals(payload, crypto.decrypt(second, password))
        // Same key and salt, but every file still gets a fresh nonce.
        assertFalse(crypto.parseHeader(first).nonce.contentEquals(crypto.parseHeader(second).nonce))
        assertEquals(
            BackupException.Reason.AUTHENTICATION_FAILED,
            assertThrows(BackupException::class.java) { crypto.decrypt(first, "wrong password".toCharArray()) }.reason,
        )
    }

    @Test
    fun unicodePasswordsWork() {
        val unicode = "pässwörd-ключ-密码".toCharArray()
        val file = crypto.encrypt(payload, unicode, iterations)
        assertArrayEquals(payload, crypto.decrypt(file, unicode))
    }
}
