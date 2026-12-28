package com.example.authenticator.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction over the Android Keystore so the vault logic can be unit-tested with a
 * software fake. Keys never leave the Keystore; callers only get ciphertext back.
 */
interface KeyStoreManager {
    fun hasKey(alias: String): Boolean

    /**
     * Creates a non-exportable AES-256-GCM key. When [requireUserAuthentication] is true
     * the key can only be used shortly after the user authenticated with a strong
     * biometric or the device credential.
     */
    fun generateKey(alias: String, requireUserAuthentication: Boolean)

    fun encrypt(alias: String, plaintext: ByteArray, associatedData: ByteArray): SealedBox

    fun decrypt(alias: String, box: SealedBox, associatedData: ByteArray): ByteArray

    fun deleteKey(alias: String)
}

@Singleton
class AndroidKeyStoreManager @Inject constructor(
    @ApplicationContext private val context: Context,
) : KeyStoreManager {

    override fun hasKey(alias: String): Boolean = mapErrors { keyStore().containsAlias(alias) }

    override fun generateKey(alias: String, requireUserAuthentication: Boolean) {
        val strongBoxAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        if (strongBoxAvailable) {
            try {
                generate(alias, requireUserAuthentication, strongBox = true)
                if (requireUserAuthentication || selfTest(alias)) return
                deleteKey(alias)
            } catch (e: GeneralSecurityException) {
                deleteKeyQuietly(alias)
            } catch (e: ProviderException) {
                // Includes StrongBoxUnavailableException; fall back to the TEE.
                deleteKeyQuietly(alias)
            }
        }
        try {
            generate(alias, requireUserAuthentication, strongBox = false)
        } catch (e: GeneralSecurityException) {
            throw VaultException.KeystoreUnavailable(e)
        } catch (e: ProviderException) {
            throw VaultException.KeystoreUnavailable(e)
        } catch (e: IllegalStateException) {
            // Thrown when an auth-bound key is requested without a secure lock screen.
            throw VaultException.KeystoreUnavailable(e)
        }
    }

    private fun generate(alias: String, requireUserAuthentication: Boolean, strongBox: Boolean) {
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)

        if (requireUserAuthentication) {
            builder.setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(
                    AUTH_VALIDITY_SECONDS,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(AUTH_VALIDITY_SECONDS)
            }
        }
        if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(builder.build())
        generator.generateKey()
    }

    /** Some StrongBox implementations generate keys they cannot use. Verify before relying on one. */
    private fun selfTest(alias: String): Boolean = try {
        val probe = ByteArray(32) { it.toByte() }
        val aad = "self-test".toByteArray()
        val box = encrypt(alias, probe, aad)
        val roundTrip = decrypt(alias, box, aad)
        roundTrip.contentEquals(probe).also { roundTrip.fill(0) }
    } catch (e: VaultException) {
        false
    }

    override fun encrypt(alias: String, plaintext: ByteArray, associatedData: ByteArray): SealedBox =
        mapErrors {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey(alias))
            cipher.updateAAD(associatedData)
            val ciphertext = cipher.doFinal(plaintext)
            SealedBox(cipher.iv, ciphertext)
        }

    override fun decrypt(alias: String, box: SealedBox, associatedData: ByteArray): ByteArray =
        mapErrors {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(alias), GCMParameterSpec(TAG_BITS, box.iv))
            cipher.updateAAD(associatedData)
            cipher.doFinal(box.ciphertext)
        }

    override fun deleteKey(alias: String) {
        mapErrors {
            val ks = keyStore()
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        }
    }

    private fun deleteKeyQuietly(alias: String) {
        try {
            deleteKey(alias)
        } catch (_: VaultException) {
            // Nothing else can be done; generation will be retried without StrongBox.
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun secretKey(alias: String): SecretKey =
        keyStore().getKey(alias, null) as? SecretKey ?: throw VaultException.KeyMissing()

    private inline fun <T> mapErrors(block: () -> T): T = try {
        block()
    } catch (e: VaultException) {
        throw e
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw VaultException.KeyInvalidated(e)
    } catch (e: UserNotAuthenticatedException) {
        throw VaultException.AuthenticationRequired(e)
    } catch (e: AEADBadTagException) {
        throw VaultException.Corrupted(e)
    } catch (e: GeneralSecurityException) {
        throw VaultException.KeystoreUnavailable(e)
    } catch (e: ProviderException) {
        throw VaultException.KeystoreUnavailable(e)
    } catch (e: IOException) {
        throw VaultException.KeystoreUnavailable(e)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
        private const val KEY_SIZE_BITS = 256

        /** How long an authentication unlocks the auth-bound wrapping key. */
        const val AUTH_VALIDITY_SECONDS = 30
    }
}
