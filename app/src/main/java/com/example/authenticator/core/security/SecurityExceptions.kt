package com.example.authenticator.core.security

/**
 * Failures raised by the security layer. Messages are generic on purpose: they never
 * include key material, plaintext, passwords or OTP codes.
 */
sealed class VaultException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The in-memory vault key is not available (app locked or not yet unlocked). */
    class Locked : VaultException("Vault is locked")

    /** The Keystore requires a fresh user authentication before the key can be used. */
    class AuthenticationRequired(cause: Throwable? = null) :
        VaultException("User authentication required", cause)

    /** Android permanently invalidated the key (e.g. the screen lock was removed). */
    class KeyInvalidated(cause: Throwable? = null) :
        VaultException("Keystore key permanently invalidated", cause)

    /** The expected Keystore key or wrapped vault key does not exist. */
    class KeyMissing : VaultException("Encryption key missing")

    /** Authenticated decryption failed: data was modified or the wrong key was used. */
    class Corrupted(cause: Throwable? = null) : VaultException("Encrypted data failed authentication", cause)

    /** The Keystore could not be used for another reason (may be transient). */
    class KeystoreUnavailable(cause: Throwable? = null) : VaultException("Keystore unavailable", cause)
}

/** Ciphertext with its nonce. Equality compares contents; `toString` never prints bytes. */
class SealedBox(val iv: ByteArray, val ciphertext: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is SealedBox && iv.contentEquals(other.iv) && ciphertext.contentEquals(other.ciphertext)

    override fun hashCode(): Int = 31 * iv.contentHashCode() + ciphertext.contentHashCode()

    override fun toString(): String = "SealedBox(iv=${iv.size}B, ciphertext=${ciphertext.size}B)"
}
