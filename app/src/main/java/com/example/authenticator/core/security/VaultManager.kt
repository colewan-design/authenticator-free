package com.example.authenticator.core.security

import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Anything that holds secret-derived data in memory and must be wiped when the vault locks. */
interface SessionSensitiveCache {
    fun clearSensitiveData()
}

enum class VaultUnavailableReason {
    /** Android permanently invalidated the Keystore key (for example, the screen lock was removed). */
    KEY_INVALIDATED,

    /** The Keystore key or the wrapped vault key is missing while encrypted data exists. */
    KEY_MISSING,

    /** The wrapped vault key failed authentication or could not be parsed. */
    CORRUPTED,

    /** The Keystore reported an error that may be temporary. */
    KEYSTORE_ERROR,
}

sealed interface VaultState {
    data object Initializing : VaultState
    data object Unlocked : VaultState

    /** The vault key is not in memory. [requiresAuthentication] is false when it can be unwrapped silently. */
    data class Locked(val requiresAuthentication: Boolean) : VaultState

    data class Unavailable(val reason: VaultUnavailableReason) : VaultState
}

sealed interface UnlockResult {
    data object Success : UnlockResult
    data object AuthenticationRequired : UnlockResult
    data class Failed(val reason: VaultUnavailableReason) : UnlockResult
}

/**
 * Owns the vault key (VK) — a random 256-bit AES key that encrypts every account secret.
 *
 * VK is persisted only in wrapped form (AES-GCM under a non-exportable Android Keystore
 * key). When the app lock is enabled, the wrapping key is authentication-bound, so the
 * Keystore itself refuses to release VK until the user authenticates.
 *
 * Invariants:
 * * VK is never written to disk in plaintext and never logged.
 * * An existing wrapped key is never overwritten by a newly generated one. A missing or
 *   invalidated key moves the vault to [VaultState.Unavailable]; only an explicit user
 *   reset ([reset]) removes data.
 * * VK is zero-filled on [lock].
 */
@Singleton
class VaultManager @Inject constructor(
    private val keyStore: KeyStoreManager,
    private val storage: VaultKeyStorage,
    private val random: SecureRandom,
    private val sensitiveCaches: Set<@JvmSuppressWildcards SessionSensitiveCache>,
) {
    private val monitor = Any()
    private val _state = MutableStateFlow<VaultState>(VaultState.Initializing)
    val state: StateFlow<VaultState> = _state.asStateFlow()

    private val _authBound = MutableStateFlow(false)

    /** Observable form of [isAuthBound]. */
    val authBound: StateFlow<Boolean> = _authBound.asStateFlow()

    private var keyBytes: ByteArray? = null
    private var key: SecretKeySpec? = null
    private var wrapped: WrappedVaultKey? = null
        set(value) {
            field = value
            _authBound.value = value?.authBound == true
        }

    val isUnlocked: Boolean get() = synchronized(monitor) { key != null }

    /** True when the wrapping key requires user authentication (app lock enabled). */
    val isAuthBound: Boolean get() = synchronized(monitor) { wrapped?.authBound == true }

    /**
     * Opens or creates the vault at start-up. Safe to call more than once; only the
     * first call while [VaultState.Initializing] has an effect.
     *
     * @param hasEncryptedData whether the database already holds encrypted secrets.
     */
    fun bootstrap(hasEncryptedData: Boolean): VaultState = synchronized(monitor) {
        if (_state.value != VaultState.Initializing) return _state.value
        val stored = try {
            storage.read()
        } catch (e: VaultException.Corrupted) {
            return setState(VaultState.Unavailable(VaultUnavailableReason.CORRUPTED))
        }
        if (stored == null) {
            if (hasEncryptedData) {
                return setState(VaultState.Unavailable(VaultUnavailableReason.KEY_MISSING))
            }
            return try {
                createNewVault()
                _state.value
            } catch (e: VaultException) {
                setState(VaultState.Unavailable(VaultUnavailableReason.KEYSTORE_ERROR))
            }
        }
        wrapped = stored
        val aliasPresent = try {
            keyStore.hasKey(stored.alias)
        } catch (e: VaultException) {
            return setState(VaultState.Unavailable(VaultUnavailableReason.KEYSTORE_ERROR))
        }
        if (!aliasPresent) return setState(VaultState.Unavailable(VaultUnavailableReason.KEY_MISSING))
        if (stored.authBound) return setState(VaultState.Locked(requiresAuthentication = true))
        unlockLocked()
        _state.value
    }

    /** Retries start-up after a transient Keystore error. */
    fun retryBootstrap(hasEncryptedData: Boolean): VaultState = synchronized(monitor) {
        val current = _state.value
        if (current is VaultState.Unavailable && current.reason == VaultUnavailableReason.KEYSTORE_ERROR) {
            _state.value = VaultState.Initializing
        }
        bootstrap(hasEncryptedData)
    }

    /**
     * Unwraps VK. For an auth-bound vault this must be called right after a successful
     * BiometricPrompt; otherwise the Keystore answers [UnlockResult.AuthenticationRequired].
     */
    fun unlock(): UnlockResult = synchronized(monitor) { unlockLocked() }

    private fun unlockLocked(): UnlockResult {
        if (key != null) return UnlockResult.Success.also { setState(VaultState.Unlocked) }
        val stored = wrapped ?: return fail(VaultUnavailableReason.KEY_MISSING)
        return try {
            val vk = keyStore.decrypt(stored.alias, stored.box, WRAP_AAD)
            if (vk.size != VAULT_KEY_BYTES) {
                vk.fill(0)
                return fail(VaultUnavailableReason.CORRUPTED)
            }
            installKey(vk)
            setState(VaultState.Unlocked)
            UnlockResult.Success
        } catch (e: VaultException.AuthenticationRequired) {
            setState(VaultState.Locked(requiresAuthentication = true))
            UnlockResult.AuthenticationRequired
        } catch (e: VaultException.KeyInvalidated) {
            fail(VaultUnavailableReason.KEY_INVALIDATED)
        } catch (e: VaultException.KeyMissing) {
            fail(VaultUnavailableReason.KEY_MISSING)
        } catch (e: VaultException.Corrupted) {
            fail(VaultUnavailableReason.CORRUPTED)
        } catch (e: VaultException) {
            fail(VaultUnavailableReason.KEYSTORE_ERROR)
        }
    }

    /** Wipes VK and every registered cache. */
    fun lock() = synchronized(monitor) {
        wipeKey()
        sensitiveCaches.forEach { it.clearSensitiveData() }
        val current = _state.value
        if (current == VaultState.Unlocked) {
            setState(VaultState.Locked(requiresAuthentication = wrapped?.authBound == true))
        }
    }

    /** Runs [block] with VK. @throws VaultException.Locked when the vault is locked. */
    fun <T> withVaultKey(block: (SecretKey) -> T): T {
        val current = synchronized(monitor) { key } ?: throw VaultException.Locked()
        return block(current)
    }

    /**
     * Step 1 of enabling the app lock: creates the auth-bound wrapping key. The caller
     * then shows BiometricPrompt and calls [completeAuthBinding] on success.
     */
    fun prepareAuthBinding(): Unit = synchronized(monitor) {
        if (key == null) throw VaultException.Locked()
        keyStore.deleteKey(ALIAS_AUTH)
        keyStore.generateKey(ALIAS_AUTH, requireUserAuthentication = true)
    }

    /**
     * Step 2: re-wraps VK with the auth-bound key, verifies the new wrap can be opened,
     * persists it and only then deletes the old device key.
     */
    fun completeAuthBinding() {
        synchronized(monitor) {
            val vk = keyBytes ?: throw VaultException.Locked()
            if (wrapped?.authBound == true) return
            try {
                rewrap(vk, ALIAS_AUTH, authBound = true)
            } catch (e: VaultException) {
                runCatching { keyStore.deleteKey(ALIAS_AUTH) }
                throw e
            }
            runCatching { keyStore.deleteKey(ALIAS_DEVICE) }
        }
    }

    /** Abandons a prepared auth binding (prompt cancelled). */
    fun cancelAuthBinding() {
        synchronized(monitor) {
            if (wrapped?.authBound != true) runCatching { keyStore.deleteKey(ALIAS_AUTH) }
        }
    }

    /** Disables the app lock: re-wraps VK with a key that does not require authentication. */
    fun removeAuthBinding() {
        synchronized(monitor) {
            removeAuthBindingLocked()
        }
    }

    private fun removeAuthBindingLocked() {
        val vk = keyBytes ?: throw VaultException.Locked()
        if (wrapped?.authBound != true) return
        keyStore.deleteKey(ALIAS_DEVICE)
        keyStore.generateKey(ALIAS_DEVICE, requireUserAuthentication = false)
        try {
            rewrap(vk, ALIAS_DEVICE, authBound = false)
        } catch (e: VaultException) {
            runCatching { keyStore.deleteKey(ALIAS_DEVICE) }
            throw e
        }
        runCatching { keyStore.deleteKey(ALIAS_AUTH) }
    }

    /**
     * Confirms that the Keystore accepted a recent authentication (used before revealing
     * secrets). For a vault without app lock there is no auth-bound key, so the result
     * relies on the BiometricPrompt result alone.
     */
    fun verifyRecentAuthentication(): UnlockResult = synchronized(monitor) {
        val stored = wrapped ?: return UnlockResult.Failed(VaultUnavailableReason.KEY_MISSING)
        if (!stored.authBound) return UnlockResult.Success
        return try {
            keyStore.decrypt(stored.alias, stored.box, WRAP_AAD).fill(0)
            UnlockResult.Success
        } catch (e: VaultException.AuthenticationRequired) {
            UnlockResult.AuthenticationRequired
        } catch (e: VaultException.KeyInvalidated) {
            fail(VaultUnavailableReason.KEY_INVALIDATED)
        } catch (e: VaultException) {
            UnlockResult.Failed(VaultUnavailableReason.KEYSTORE_ERROR)
        }
    }

    /**
     * Explicit, user-confirmed reset: deletes the wrapped key and both Keystore keys and
     * creates a fresh vault. Callers must erase encrypted data first.
     */
    fun reset(): Unit = synchronized(monitor) {
        wipeKey()
        sensitiveCaches.forEach { it.clearSensitiveData() }
        storage.delete()
        runCatching { keyStore.deleteKey(ALIAS_DEVICE) }
        runCatching { keyStore.deleteKey(ALIAS_AUTH) }
        wrapped = null
        _state.value = VaultState.Initializing
        try {
            createNewVault()
        } catch (e: VaultException) {
            setState(VaultState.Unavailable(VaultUnavailableReason.KEYSTORE_ERROR))
        }
        Unit
    }

    private fun createNewVault() {
        check(!storage.exists()) { "Refusing to replace an existing vault key" }
        val vk = ByteArray(VAULT_KEY_BYTES).also(random::nextBytes)
        try {
            // An orphaned alias without a wrapped key cannot decrypt anything; replace it.
            keyStore.deleteKey(ALIAS_DEVICE)
            keyStore.generateKey(ALIAS_DEVICE, requireUserAuthentication = false)
            rewrap(vk, ALIAS_DEVICE, authBound = false)
            installKey(vk)
            setState(VaultState.Unlocked)
        } catch (e: VaultException) {
            vk.fill(0)
            throw e
        }
    }

    private fun rewrap(vk: ByteArray, alias: String, authBound: Boolean) {
        val box = keyStore.encrypt(alias, vk, WRAP_AAD)
        val check = keyStore.decrypt(alias, box, WRAP_AAD)
        val matches = check.contentEquals(vk)
        check.fill(0)
        if (!matches) throw VaultException.Corrupted()
        val newWrapped = WrappedVaultKey(alias = alias, authBound = authBound, box = box)
        storage.write(newWrapped)
        wrapped = newWrapped
    }

    private fun installKey(vk: ByteArray) {
        wipeKey()
        keyBytes = vk
        key = SecretKeySpec(vk, "AES")
    }

    private fun wipeKey() {
        keyBytes?.fill(0)
        keyBytes = null
        // SecretKeySpec keeps an internal copy that the platform does not let us wipe
        // reliably; dropping the reference makes it eligible for garbage collection.
        key = null
    }

    private fun fail(reason: VaultUnavailableReason): UnlockResult {
        wipeKey()
        setState(VaultState.Unavailable(reason))
        return UnlockResult.Failed(reason)
    }

    private fun setState(state: VaultState): VaultState {
        _state.value = state
        return state
    }

    companion object {
        const val ALIAS_DEVICE = "vault_wrap_v1"
        const val ALIAS_AUTH = "vault_wrap_auth_v1"
        const val VAULT_KEY_BYTES = 32
        val WRAP_AAD: ByteArray = "authenticator-vault-key-v1".toByteArray(Charsets.UTF_8)
    }
}
