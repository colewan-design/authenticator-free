package com.example.authenticator.core.security

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.security.spec.InvalidKeySpecException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason {
        /** File exceeds the size limit. */
        TOO_LARGE,

        /** Not a backup file produced by this app (bad magic or truncated header). */
        INVALID_FORMAT,

        /** Produced by a newer, unknown format version. */
        UNSUPPORTED_VERSION,

        /** Header parameters (KDF, iterations, salt, nonce) are outside the accepted range. */
        INVALID_PARAMETERS,

        /** Wrong password, or the file was modified or damaged. Indistinguishable by design. */
        AUTHENTICATION_FAILED,

        /** Decrypted content is not a valid backup payload. */
        INVALID_CONTENT,
    }
}

/** Parsed, validated backup header. */
data class BackupHeader(
    val version: Int,
    val kdf: Int,
    val iterations: Int,
    val salt: ByteArray,
    val nonce: ByteArray,
    /** Number of header bytes; the header is the GCM associated data. */
    val length: Int,
)

/**
 * Password-based, portable backup encryption.
 *
 * * Key derivation: PBKDF2-HMAC-SHA256 (NIST SP 800-132) from the platform JCA,
 *   600 000 iterations by default, 128-bit random salt.
 * * Encryption: AES-256-GCM with a random 96-bit nonce.
 * * The complete header (magic, version, KDF id, iterations, salt, nonce) is
 *   authenticated as GCM associated data.
 * * Header parameters are validated before the KDF runs, so a crafted file cannot
 *   force an excessive number of iterations.
 *
 * Nothing here depends on the Android Keystore, so backups restore on any device.
 */
class BackupCrypto(private val random: SecureRandom = SecureRandom()) {

    fun encrypt(plaintext: ByteArray, password: CharArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Unsupported iteration count" }
        require(password.size >= MIN_PASSWORD_LENGTH) { "Password too short" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val keyBytes = deriveKey(password, salt, iterations)
        try {
            return encryptWithKey(plaintext, keyBytes, salt, iterations)
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * Encrypts with a key previously derived by [deriveKey] for [salt] and [iterations].
     * Used by automatic backups, which store the derived key (protected by the vault key)
     * instead of the password. Files are identical in format and open with the password.
     */
    fun encryptWithKey(plaintext: ByteArray, keyBytes: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        require(keyBytes.size == KEY_BITS / 8) { "Invalid key" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Unsupported iteration count" }
        require(salt.size in MIN_SALT_BYTES..MAX_SALT_BYTES) { "Invalid salt" }
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val header = buildHeader(iterations, salt, nonce)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plaintext)
    }

    /** Fresh random salt for a new password-derived key. */
    fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also(random::nextBytes)

    fun decrypt(data: ByteArray, password: CharArray): ByteArray {
        val header = parseHeader(data)
        val keyBytes = deriveKey(password, header.salt, header.iterations)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, header.nonce))
            cipher.updateAAD(data, 0, header.length)
            return cipher.doFinal(data, header.length, data.size - header.length)
        } catch (e: AEADBadTagException) {
            throw BackupException(BackupException.Reason.AUTHENTICATION_FAILED, e)
        } catch (e: GeneralSecurityException) {
            throw BackupException(BackupException.Reason.AUTHENTICATION_FAILED, e)
        } finally {
            keyBytes.fill(0)
        }
    }

    /** Validates the header without running the KDF. */
    fun parseHeader(data: ByteArray): BackupHeader {
        if (data.size > MAX_FILE_BYTES) throw BackupException(BackupException.Reason.TOO_LARGE)
        if (data.size < MIN_HEADER_BYTES) throw BackupException(BackupException.Reason.INVALID_FORMAT)
        val buffer = ByteBuffer.wrap(data)
        val magic = ByteArray(MAGIC.size).also { buffer.get(it) }
        if (!magic.contentEquals(MAGIC)) throw BackupException(BackupException.Reason.INVALID_FORMAT)

        val version = buffer.get().toInt() and 0xFF
        if (version != FORMAT_VERSION) throw BackupException(BackupException.Reason.UNSUPPORTED_VERSION)

        val kdf = buffer.get().toInt() and 0xFF
        if (kdf != KDF_PBKDF2_HMAC_SHA256) throw BackupException(BackupException.Reason.INVALID_PARAMETERS)

        val iterations = buffer.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw BackupException(BackupException.Reason.INVALID_PARAMETERS)
        }

        val saltLength = buffer.get().toInt() and 0xFF
        if (saltLength !in MIN_SALT_BYTES..MAX_SALT_BYTES) {
            throw BackupException(BackupException.Reason.INVALID_PARAMETERS)
        }
        if (buffer.remaining() < saltLength + 1) throw BackupException(BackupException.Reason.INVALID_FORMAT)
        val salt = ByteArray(saltLength).also { buffer.get(it) }

        val nonceLength = buffer.get().toInt() and 0xFF
        if (nonceLength != NONCE_BYTES) throw BackupException(BackupException.Reason.INVALID_PARAMETERS)
        if (buffer.remaining() < nonceLength + TAG_BITS / 8) {
            throw BackupException(BackupException.Reason.INVALID_FORMAT)
        }
        val nonce = ByteArray(nonceLength).also { buffer.get(it) }

        return BackupHeader(version, kdf, iterations, salt, nonce, buffer.position())
    }

    private fun buildHeader(iterations: Int, salt: ByteArray, nonce: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(FORMAT_VERSION)
        out.write(KDF_PBKDF2_HMAC_SHA256)
        out.write(ByteBuffer.allocate(4).putInt(iterations).array())
        out.write(salt.size)
        out.write(salt)
        out.write(nonce.size)
        out.write(nonce)
        return out.toByteArray()
    }

    /** PBKDF2-HMAC-SHA256 → 256-bit key. The caller wipes the result. */
    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } catch (e: InvalidKeySpecException) {
            throw BackupException(BackupException.Reason.INVALID_PARAMETERS, e)
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        val MAGIC: ByteArray = byteArrayOf('O'.code.toByte(), 'T'.code.toByte(), 'P'.code.toByte(), 'B'.code.toByte())
        const val FORMAT_VERSION = 1
        const val KDF_PBKDF2_HMAC_SHA256 = 1
        const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val TAG_BITS = 128

        const val DEFAULT_ITERATIONS = 600_000
        const val MIN_ITERATIONS = 100_000
        const val MAX_ITERATIONS = 5_000_000

        const val SALT_BYTES = 16
        const val MIN_SALT_BYTES = 16
        const val MAX_SALT_BYTES = 64
        const val NONCE_BYTES = 12

        const val MIN_PASSWORD_LENGTH = 8
        const val MAX_FILE_BYTES = 8 * 1024 * 1024

        /** magic + version + kdf + iterations + saltLen + salt(16) + nonceLen + nonce(12) */
        private const val MIN_HEADER_BYTES = 4 + 1 + 1 + 4 + 1 + MIN_SALT_BYTES + 1 + NONCE_BYTES

        const val FILE_EXTENSION = "otpbackup"
        const val MIME_TYPE = "application/octet-stream"
    }
}
