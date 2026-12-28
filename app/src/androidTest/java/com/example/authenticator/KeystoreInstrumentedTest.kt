package com.example.authenticator

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.crypto.TotpGenerator
import com.example.authenticator.core.security.AndroidKeyStoreManager
import com.example.authenticator.core.security.EncryptionManager
import com.example.authenticator.core.security.FileVaultKeyStorage
import com.example.authenticator.core.security.SealedBox
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.VaultState
import com.example.authenticator.core.security.VaultUnavailableReason
import java.security.SecureRandom
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs against the real Android Keystore on a device or emulator. */
@RunWith(AndroidJUnit4::class)
class KeystoreInstrumentedTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val keyStore = AndroidKeyStoreManager(context)
    private val alias = "instrumented_test_key"

    @Before
    fun setUp() {
        keyStore.deleteKey(alias)
        cleanVault()
    }

    @After
    fun tearDown() {
        keyStore.deleteKey(alias)
        cleanVault()
    }

    private fun cleanVault() {
        keyStore.deleteKey(VaultManager.ALIAS_DEVICE)
        keyStore.deleteKey(VaultManager.ALIAS_AUTH)
        FileVaultKeyStorage(context).delete()
    }

    @Test
    fun keystoreKeyEncryptsWithRandomNonceAndRejectsTampering() {
        keyStore.generateKey(alias, requireUserAuthentication = false)
        assertTrue(keyStore.hasKey(alias))
        val aad = "aad".toByteArray()
        val plaintext = ByteArray(32) { it.toByte() }

        val a = keyStore.encrypt(alias, plaintext, aad)
        val b = keyStore.encrypt(alias, plaintext, aad)
        assertEquals(12, a.iv.size)
        assertFalse("Keystore must generate a fresh IV", a.iv.contentEquals(b.iv))
        assertArrayEquals(plaintext, keyStore.decrypt(alias, a, aad))

        val tampered = SealedBox(a.iv, a.ciphertext.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() })
        assertThrows(VaultException.Corrupted::class.java) { keyStore.decrypt(alias, tampered, aad) }
        assertThrows(VaultException.Corrupted::class.java) { keyStore.decrypt(alias, a, "other".toByteArray()) }
    }

    @Test
    fun missingKeyIsReported() {
        assertThrows(VaultException.KeyMissing::class.java) { keyStore.encrypt(alias, ByteArray(1), ByteArray(0)) }
    }

    @Test
    fun vaultWithRealKeystoreEncryptsSecretsAndSurvivesRestart() {
        val vault = VaultManager(keyStore, FileVaultKeyStorage(context), SecureRandom(), emptySet())
        assertEquals(VaultState.Unlocked, vault.bootstrap(hasEncryptedData = false))
        val protector = EncryptionManager(vault, SecureRandom())
        val id = UUID.randomUUID()
        val secret = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
        val encrypted = protector.encrypt(id, secret)

        val reopened = VaultManager(keyStore, FileVaultKeyStorage(context), SecureRandom(), emptySet())
        assertEquals(VaultState.Unlocked, reopened.bootstrap(hasEncryptedData = true))
        val decrypted = EncryptionManager(reopened, SecureRandom()).decrypt(id, encrypted)
        assertEquals(TotpGenerator.generate(secret, 59), TotpGenerator.generate(decrypted, 59))
    }

    @Test
    fun deletedKeystoreKeyIsNeverSilentlyReplaced() {
        val vault = VaultManager(keyStore, FileVaultKeyStorage(context), SecureRandom(), emptySet())
        vault.bootstrap(hasEncryptedData = false)
        keyStore.deleteKey(VaultManager.ALIAS_DEVICE)

        val reopened = VaultManager(keyStore, FileVaultKeyStorage(context), SecureRandom(), emptySet())
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.KEY_MISSING), reopened.bootstrap(hasEncryptedData = true))
        assertTrue(FileVaultKeyStorage(context).exists())
        assertFalse(keyStore.hasKey(VaultManager.ALIAS_DEVICE))
    }
}
