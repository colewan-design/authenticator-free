package com.example.authenticator.testing

import com.example.authenticator.core.security.AesGcm
import com.example.authenticator.core.security.FileVaultKeyStorage
import com.example.authenticator.core.security.KeyStoreManager
import com.example.authenticator.core.security.SealedBox
import com.example.authenticator.core.security.SessionSensitiveCache
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultKeyStorage
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.WrappedVaultKey
import com.example.authenticator.core.utils.Clock
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Software stand-in for the Android Keystore. Behaviour that matters to the vault is
 * modelled explicitly: authentication-bound keys, permanent invalidation and missing keys.
 */
class FakeKeyStoreManager : KeyStoreManager {
    private class Entry(val key: SecretKey, val requiresAuth: Boolean, var invalidated: Boolean = false)

    private val entries = HashMap<String, Entry>()
    private val random = SecureRandom()

    /** Simulates a recent successful BiometricPrompt / device-credential authentication. */
    var userAuthenticated = false

    /** Simulates removal of the secure lock screen: auth-bound key generation fails. */
    var deviceSecure = true

    /** Simulates a transient Keystore failure. */
    var failGeneration = false

    override fun hasKey(alias: String): Boolean = entries.containsKey(alias)

    override fun generateKey(alias: String, requireUserAuthentication: Boolean) {
        if (failGeneration) throw VaultException.KeystoreUnavailable()
        if (requireUserAuthentication && !deviceSecure) throw VaultException.KeystoreUnavailable()
        val generator = KeyGenerator.getInstance("AES").apply { init(256) }
        entries[alias] = Entry(generator.generateKey(), requireUserAuthentication)
    }

    override fun encrypt(alias: String, plaintext: ByteArray, associatedData: ByteArray): SealedBox =
        AesGcm.encrypt(usableKey(alias), plaintext, associatedData, random)

    override fun decrypt(alias: String, box: SealedBox, associatedData: ByteArray): ByteArray =
        AesGcm.decrypt(usableKey(alias), box, associatedData)

    override fun deleteKey(alias: String) {
        entries.remove(alias)
    }

    fun invalidate(alias: String) {
        entries[alias]?.invalidated = true
    }

    fun isAuthBound(alias: String): Boolean = entries[alias]?.requiresAuth == true

    private fun usableKey(alias: String): SecretKey {
        val entry = entries[alias] ?: throw VaultException.KeyMissing()
        if (entry.invalidated) throw VaultException.KeyInvalidated()
        if (entry.requiresAuth && !userAuthenticated) throw VaultException.AuthenticationRequired()
        return entry.key
    }
}

/** Stores the wrapped key using the production binary encoding. */
class InMemoryVaultKeyStorage : VaultKeyStorage {
    var bytes: ByteArray? = null

    override fun read(): WrappedVaultKey? = bytes?.let(FileVaultKeyStorage::decode)
    override fun write(key: WrappedVaultKey) {
        bytes = FileVaultKeyStorage.encode(key)
    }
    override fun delete() {
        bytes = null
    }
    override fun exists(): Boolean = bytes != null
}

class CountingCache : SessionSensitiveCache {
    var clears = 0
    override fun clearSensitiveData() {
        clears++
    }
}

class FakeClock(var now: Long = 1_700_000_010_000L, var elapsed: Long = 0L) : Clock {
    override fun nowMillis(): Long = now
    override fun elapsedRealtime(): Long = elapsed
}

fun newVault(
    keyStore: FakeKeyStoreManager = FakeKeyStoreManager(),
    storage: InMemoryVaultKeyStorage = InMemoryVaultKeyStorage(),
    caches: Set<SessionSensitiveCache> = emptySet(),
): VaultManager = VaultManager(keyStore, storage, SecureRandom(), caches)
