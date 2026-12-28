package com.example.authenticator.domain.usecase

import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.domain.repository.SecretProtector
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerateOtpCodesUseCaseTest {

    /** "Encrypts" by storing plaintext; counts decryptions and records whether returned buffers were wiped. */
    private class RecordingProtector : SecretProtector {
        var decryptions = 0
        var locked = false
        var corrupted = false
        val handedOut = mutableListOf<ByteArray>()

        override fun encrypt(accountId: UUID, secret: ByteArray) = EncryptedSecret(secret.copyOf(), ByteArray(12))
        override fun decrypt(accountId: UUID, encrypted: EncryptedSecret): ByteArray {
            if (locked) throw VaultException.Locked()
            if (corrupted) throw VaultException.Corrupted()
            decryptions++
            return encrypted.ciphertext.copyOf().also { handedOut += it }
        }
        override fun encryptItem(itemId: UUID, data: ByteArray) = EncryptedSecret(data.copyOf(), ByteArray(12))
        override fun decryptItem(itemId: UUID, encrypted: EncryptedSecret) = encrypted.ciphertext.copyOf()
        override fun isUnlocked() = !locked
    }

    private val protector = RecordingProtector()
    private val useCase = GenerateOtpCodesUseCase(protector, OtpCodeCache())

    private fun account(type: OtpType = OtpType.TOTP, counter: Long = 0, digits: Int = 8) = Account(
        id = UUID.randomUUID(),
        issuer = "RFC",
        accountName = "test",
        secret = EncryptedSecret("12345678901234567890".toByteArray(), ByteArray(12)),
        type = type,
        algorithm = OtpAlgorithm.SHA1,
        digits = digits,
        period = 30,
        counter = counter,
        categoryId = null,
        color = "#00796B",
        icon = "letter",
        isFavorite = false,
        sortOrder = 0,
        createdAt = 0,
        updatedAt = 0,
    )

    @Test
    fun producesRfcCodes() {
        val totp = account()
        assertEquals("94287082", useCase(listOf(totp), 59_000L)[totp.id]?.code)
        assertEquals("07081804", useCase(listOf(totp), 1_111_111_109_000L)[totp.id]?.code)
        val hotp = account(type = OtpType.HOTP, counter = 1, digits = 6)
        assertEquals("287082", useCase(listOf(hotp), 0L)[hotp.id]?.code)
    }

    @Test
    fun decryptsOncePerTimeStepAndWipesPlaintext() {
        val totp = account()
        // 30 ticks inside one time step → a single decryption.
        for (second in 0 until 30) useCase(listOf(totp), 1_700_000_010_000L + second * 1000L)
        assertEquals(1, protector.decryptions)
        useCase(listOf(totp), 1_700_000_040_000L)
        assertEquals(2, protector.decryptions)
        assertTrue("decrypted secrets must be zero-filled", protector.handedOut.all { buf -> buf.all { it == 0.toByte() } })
    }

    @Test
    fun countdownAndWarningWindow() {
        val totp = account()
        val early = useCase(listOf(totp), 1_700_000_010_000L)[totp.id]!!
        assertEquals(30, early.secondsRemaining)
        assertEquals(1f, early.progress, 0.0001f)
        assertFalse(early.isExpiring)

        val sixLeft = useCase(listOf(totp), 1_700_000_034_000L)[totp.id]!!
        assertEquals(6, sixLeft.secondsRemaining)
        assertFalse(sixLeft.isExpiring)

        val fiveLeft = useCase(listOf(totp), 1_700_000_035_000L)[totp.id]!!
        assertEquals(5, fiveLeft.secondsRemaining)
        assertTrue(fiveLeft.isExpiring)
    }

    @Test
    fun hotpCodeChangesOnlyWithTheStoredCounter() {
        val hotp = account(type = OtpType.HOTP, counter = 3, digits = 6)
        val first = useCase(listOf(hotp), 1_000L)[hotp.id]!!.code
        val later = useCase(listOf(hotp), 999_999_000L)[hotp.id]!!.code
        assertEquals("Generating codes must never advance an HOTP counter", first, later)
        assertEquals("969429", first)
        assertEquals("338314", useCase(listOf(hotp.copy(counter = 4)), 1_000L)[hotp.id]!!.code)
    }

    @Test
    fun lockedVaultYieldsNoCode() {
        protector.locked = true
        val totp = account()
        val state = useCase(listOf(totp), 59_000L)[totp.id]!!
        assertNull(state.code)
        assertFalse(state.unavailable)
    }

    @Test
    fun corruptedSecretIsFlaggedNotDeleted() {
        protector.corrupted = true
        val totp = account()
        val state = useCase(listOf(totp), 59_000L)[totp.id]!!
        assertNull(state.code)
        assertTrue(state.unavailable)
    }

    @Test
    fun clearingTheCacheForcesRecomputation() {
        val cache = OtpCodeCache()
        val uc = GenerateOtpCodesUseCase(protector, cache)
        val totp = account()
        uc(listOf(totp), 59_000L)
        cache.clearSensitiveData()
        uc(listOf(totp), 59_000L)
        assertEquals(2, protector.decryptions)
    }
}
