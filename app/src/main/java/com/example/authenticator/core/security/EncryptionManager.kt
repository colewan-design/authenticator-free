package com.example.authenticator.core.security

import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.domain.repository.SecretProtector
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** AES-256-GCM using the platform JCA provider. A fresh random 96-bit nonce is used for every call. */
object AesGcm {
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val IV_BYTES = 12
    const val TAG_BITS = 128

    fun encrypt(key: SecretKey, plaintext: ByteArray, associatedData: ByteArray, random: SecureRandom): SealedBox {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(associatedData)
        return SealedBox(iv, cipher.doFinal(plaintext))
    }

    /** @throws VaultException.Corrupted if the ciphertext, nonce or associated data were altered. */
    fun decrypt(key: SecretKey, box: SealedBox, associatedData: ByteArray): ByteArray {
        if (box.iv.size != IV_BYTES || box.ciphertext.size < TAG_BITS / 8) {
            throw VaultException.Corrupted()
        }
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, box.iv))
            cipher.updateAAD(associatedData)
            cipher.doFinal(box.ciphertext)
        } catch (e: AEADBadTagException) {
            throw VaultException.Corrupted(e)
        }
    }
}

/**
 * Encrypts account secrets with the in-memory vault key.
 *
 * The account id is bound into every ciphertext as associated data, so an encrypted
 * secret copied onto another row fails authentication instead of producing codes
 * for the wrong account.
 */
@Singleton
class EncryptionManager @Inject constructor(
    private val vault: VaultManager,
    private val random: SecureRandom,
) : SecretProtector {

    override fun encrypt(accountId: UUID, secret: ByteArray): EncryptedSecret {
        val box = vault.withVaultKey { key -> AesGcm.encrypt(key, secret, associatedData(accountId), random) }
        return EncryptedSecret(ciphertext = box.ciphertext, iv = box.iv)
    }

    override fun decrypt(accountId: UUID, encrypted: EncryptedSecret): ByteArray =
        vault.withVaultKey { key ->
            AesGcm.decrypt(key, SealedBox(encrypted.iv, encrypted.ciphertext), associatedData(accountId))
        }

    override fun encryptItem(itemId: UUID, data: ByteArray): EncryptedSecret {
        val box = vault.withVaultKey { key -> AesGcm.encrypt(key, data, itemAssociatedData(itemId), random) }
        return EncryptedSecret(ciphertext = box.ciphertext, iv = box.iv)
    }

    override fun decryptItem(itemId: UUID, encrypted: EncryptedSecret): ByteArray =
        vault.withVaultKey { key ->
            AesGcm.decrypt(key, SealedBox(encrypted.iv, encrypted.ciphertext), itemAssociatedData(itemId))
        }

    override fun isUnlocked(): Boolean = vault.isUnlocked

    private fun associatedData(accountId: UUID): ByteArray =
        "account:$accountId".toByteArray(StandardCharsets.UTF_8)

    private fun itemAssociatedData(itemId: UUID): ByteArray =
        "vault-item:$itemId".toByteArray(StandardCharsets.UTF_8)
}
