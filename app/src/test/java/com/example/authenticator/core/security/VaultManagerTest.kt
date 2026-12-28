package com.example.authenticator.core.security

import com.example.authenticator.testing.CountingCache
import com.example.authenticator.testing.FakeKeyStoreManager
import com.example.authenticator.testing.InMemoryVaultKeyStorage
import com.example.authenticator.testing.newVault
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultManagerTest {

    private val keyStore = FakeKeyStoreManager()
    private val storage = InMemoryVaultKeyStorage()
    private val cache = CountingCache()
    private val vault = newVault(keyStore, storage, setOf(cache))

    @Test
    fun firstLaunchCreatesAndUnlocksVault() {
        assertEquals(VaultState.Unlocked, vault.bootstrap(hasEncryptedData = false))
        assertTrue(storage.exists())
        assertTrue(keyStore.hasKey(VaultManager.ALIAS_DEVICE))
        assertFalse(vault.isAuthBound)
        assertTrue(vault.isUnlocked)
    }

    @Test
    fun existingVaultIsReopenedWithTheSameKey() {
        vault.bootstrap(false)
        val manager = EncryptionManager(vault, java.security.SecureRandom())
        val id = UUID.randomUUID()
        val encrypted = manager.encrypt(id, byteArrayOf(1, 2, 3))

        val reopened = newVault(keyStore, storage)
        assertEquals(VaultState.Unlocked, reopened.bootstrap(hasEncryptedData = true))
        assertArrayEquals(byteArrayOf(1, 2, 3), EncryptionManager(reopened, java.security.SecureRandom()).decrypt(id, encrypted))
    }

    @Test
    fun encryptedDataWithoutWrappedKeyIsReportedNotReplaced() {
        val state = vault.bootstrap(hasEncryptedData = true)
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.KEY_MISSING), state)
        assertFalse("must not silently create a new key", storage.exists())
        assertFalse(keyStore.hasKey(VaultManager.ALIAS_DEVICE))
    }

    @Test
    fun missingKeystoreKeyIsReportedAndWrappedKeyIsKept() {
        vault.bootstrap(false)
        val before = storage.bytes!!.copyOf()
        keyStore.deleteKey(VaultManager.ALIAS_DEVICE)

        val reopened = newVault(keyStore, storage)
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.KEY_MISSING), reopened.bootstrap(true))
        assertArrayEquals("wrapped key must be left untouched", before, storage.bytes)
    }

    @Test
    fun invalidatedKeyIsReportedWithoutErasingAnything() {
        vault.bootstrap(false)
        val before = storage.bytes!!.copyOf()
        keyStore.invalidate(VaultManager.ALIAS_DEVICE)

        val reopened = newVault(keyStore, storage)
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.KEY_INVALIDATED), reopened.bootstrap(true))
        assertArrayEquals(before, storage.bytes)
        assertTrue(keyStore.hasKey(VaultManager.ALIAS_DEVICE))
    }

    @Test
    fun corruptedWrappedKeyIsReported() {
        vault.bootstrap(false)
        storage.bytes = storage.bytes!!.also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        val reopened = newVault(keyStore, storage)
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.CORRUPTED), reopened.bootstrap(true))

        storage.bytes = byteArrayOf(1, 2, 3)
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.CORRUPTED), newVault(keyStore, storage).bootstrap(true))
    }

    @Test
    fun lockWipesKeyAndCaches() {
        vault.bootstrap(false)
        vault.lock()
        assertFalse(vault.isUnlocked)
        assertEquals(1, cache.clears)
        assertEquals(VaultState.Locked(requiresAuthentication = false), vault.state.value)
        assertThrows(VaultException.Locked::class.java) { vault.withVaultKey { } }
        assertEquals(UnlockResult.Success, vault.unlock())
        assertTrue(vault.isUnlocked)
    }

    @Test
    fun enablingAppLockRewrapsWithAuthBoundKey() {
        vault.bootstrap(false)
        val manager = EncryptionManager(vault, java.security.SecureRandom())
        val id = UUID.randomUUID()
        val encrypted = manager.encrypt(id, "secret".toByteArray())

        vault.prepareAuthBinding()
        keyStore.userAuthenticated = true
        vault.completeAuthBinding()
        keyStore.userAuthenticated = false

        assertTrue(vault.isAuthBound)
        assertTrue(vault.authBound.value)
        assertTrue(keyStore.isAuthBound(VaultManager.ALIAS_AUTH))
        assertFalse("old device key removed", keyStore.hasKey(VaultManager.ALIAS_DEVICE))

        // After a restart the vault is locked and the Keystore demands authentication.
        val reopened = newVault(keyStore, storage)
        assertEquals(VaultState.Locked(requiresAuthentication = true), reopened.bootstrap(true))
        assertEquals(UnlockResult.AuthenticationRequired, reopened.unlock())
        assertFalse(reopened.isUnlocked)
        keyStore.userAuthenticated = true
        assertEquals(UnlockResult.Success, reopened.unlock())
        // Same vault key: existing ciphertext still opens.
        assertArrayEquals("secret".toByteArray(), EncryptionManager(reopened, java.security.SecureRandom()).decrypt(id, encrypted))
    }

    @Test
    fun failedAuthBindingLeavesVaultUnchanged() {
        vault.bootstrap(false)
        val before = storage.bytes!!.copyOf()
        vault.prepareAuthBinding()
        // User did not authenticate: the Keystore refuses the auth-bound key.
        assertThrows(VaultException.AuthenticationRequired::class.java) { vault.completeAuthBinding() }
        assertFalse(vault.isAuthBound)
        assertFalse(keyStore.hasKey(VaultManager.ALIAS_AUTH))
        assertTrue(keyStore.hasKey(VaultManager.ALIAS_DEVICE))
        assertArrayEquals(before, storage.bytes)
        assertTrue(vault.isUnlocked)
    }

    @Test
    fun appLockCannotBePreparedWithoutSecureLockScreen() {
        vault.bootstrap(false)
        keyStore.deviceSecure = false
        assertThrows(VaultException::class.java) { vault.prepareAuthBinding() }
        assertFalse(vault.isAuthBound)
    }

    @Test
    fun disablingAppLockRestoresDeviceKey() {
        vault.bootstrap(false)
        vault.prepareAuthBinding()
        keyStore.userAuthenticated = true
        vault.completeAuthBinding()

        vault.removeAuthBinding()
        assertFalse(vault.isAuthBound)
        assertTrue(keyStore.hasKey(VaultManager.ALIAS_DEVICE))
        assertFalse(keyStore.hasKey(VaultManager.ALIAS_AUTH))

        keyStore.userAuthenticated = false
        val reopened = newVault(keyStore, storage)
        assertEquals(VaultState.Unlocked, reopened.bootstrap(true))
    }

    @Test
    fun verifyRecentAuthenticationUsesTheKeystoreWhenLockIsOn() {
        vault.bootstrap(false)
        assertEquals(UnlockResult.Success, vault.verifyRecentAuthentication())
        vault.prepareAuthBinding()
        keyStore.userAuthenticated = true
        vault.completeAuthBinding()
        keyStore.userAuthenticated = false
        assertEquals(UnlockResult.AuthenticationRequired, vault.verifyRecentAuthentication())
        keyStore.userAuthenticated = true
        assertEquals(UnlockResult.Success, vault.verifyRecentAuthentication())
    }

    @Test
    fun explicitResetCreatesAFreshKey() {
        vault.bootstrap(false)
        val manager = EncryptionManager(vault, java.security.SecureRandom())
        val id = UUID.randomUUID()
        val encrypted = manager.encrypt(id, "old".toByteArray())

        vault.reset()
        assertEquals(VaultState.Unlocked, vault.state.value)
        assertNotNull(storage.bytes)
        assertThrows(VaultException.Corrupted::class.java) { manager.decrypt(id, encrypted) }
        assertTrue(cache.clears >= 1)
    }

    @Test
    fun recoveryAfterTransientKeystoreError() {
        keyStore.failGeneration = true
        assertEquals(VaultState.Unavailable(VaultUnavailableReason.KEYSTORE_ERROR), vault.bootstrap(false))
        assertFalse(storage.exists())
        assertNull(storage.bytes)

        keyStore.failGeneration = false
        assertEquals(VaultState.Unlocked, vault.retryBootstrap(false))
        assertTrue(storage.exists())
    }
}
