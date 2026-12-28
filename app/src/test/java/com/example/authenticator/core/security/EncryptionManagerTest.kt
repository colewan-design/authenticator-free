package com.example.authenticator.core.security

import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.testing.newVault
import java.security.SecureRandom
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class EncryptionManagerTest {

    private val vault = newVault()
    private lateinit var manager: EncryptionManager
    private val id = UUID.fromString("7f2c1d1e-3c55-4b2b-9d7e-2b0f6a1c9e10")
    private val secret = "12345678901234567890".toByteArray()

    @Before
    fun setUp() {
        vault.bootstrap(hasEncryptedData = false)
        manager = EncryptionManager(vault, SecureRandom())
    }

    @Test
    fun roundTrip() {
        val encrypted = manager.encrypt(id, secret)
        assertEquals(AesGcm.IV_BYTES, encrypted.iv.size)
        assertEquals(secret.size + AesGcm.TAG_BITS / 8, encrypted.ciphertext.size)
        assertFalse(encrypted.ciphertext.copyOf(secret.size).contentEquals(secret))
        assertArrayEquals(secret, manager.decrypt(id, encrypted))
    }

    @Test
    fun everyEncryptionUsesAFreshNonce() {
        val nonces = HashSet<String>()
        repeat(2_000) {
            val encrypted = manager.encrypt(id, secret)
            check(nonces.add(encrypted.iv.joinToString(","))) { "nonce reused" }
        }
        // Same plaintext, different ciphertext each time.
        assertFalse(manager.encrypt(id, secret).ciphertext.contentEquals(manager.encrypt(id, secret).ciphertext))
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val encrypted = manager.encrypt(id, secret)
        for (index in encrypted.ciphertext.indices) {
            val tampered = encrypted.ciphertext.copyOf().also { it[index] = (it[index].toInt() xor 0x01).toByte() }
            assertThrows(VaultException.Corrupted::class.java) {
                manager.decrypt(id, EncryptedSecret(tampered, encrypted.iv))
            }
        }
    }

    @Test
    fun tamperedNonceIsRejected() {
        val encrypted = manager.encrypt(id, secret)
        val badIv = encrypted.iv.copyOf().also { it[0] = (it[0].toInt() xor 0x80).toByte() }
        assertThrows(VaultException.Corrupted::class.java) { manager.decrypt(id, EncryptedSecret(encrypted.ciphertext, badIv)) }
        assertThrows(VaultException.Corrupted::class.java) {
            manager.decrypt(id, EncryptedSecret(encrypted.ciphertext, encrypted.iv.copyOf(8)))
        }
    }

    @Test
    fun truncatedCiphertextIsRejected() {
        val encrypted = manager.encrypt(id, secret)
        assertThrows(VaultException.Corrupted::class.java) {
            manager.decrypt(id, EncryptedSecret(encrypted.ciphertext.copyOf(10), encrypted.iv))
        }
    }

    @Test
    fun ciphertextIsBoundToItsAccount() {
        val encrypted = manager.encrypt(id, secret)
        assertThrows(VaultException.Corrupted::class.java) { manager.decrypt(UUID.randomUUID(), encrypted) }
    }

    @Test
    fun lockedVaultRefusesToEncryptOrDecrypt() {
        val encrypted = manager.encrypt(id, secret)
        vault.lock()
        assertThrows(VaultException.Locked::class.java) { manager.encrypt(id, secret) }
        assertThrows(VaultException.Locked::class.java) { manager.decrypt(id, encrypted) }
        assertFalse(manager.isUnlocked())
    }

    @Test
    fun anotherVaultKeyCannotDecrypt() {
        val encrypted = manager.encrypt(id, secret)
        val other = newVault().also { it.bootstrap(false) }
        assertThrows(VaultException.Corrupted::class.java) { EncryptionManager(other, SecureRandom()).decrypt(id, encrypted) }
    }

    @Test
    fun encryptedSecretToStringIsRedacted() {
        assertEquals("EncryptedSecret(<redacted>)", manager.encrypt(id, secret).toString())
    }
}
