package com.example.authenticator.core.security

import android.content.Context
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The vault key encrypted ("wrapped") by a Keystore key. Contains no plaintext key material. */
class WrappedVaultKey(
    val alias: String,
    val authBound: Boolean,
    val box: SealedBox,
)

/** Persistence for the wrapped vault key. */
interface VaultKeyStorage {
    /** @throws VaultException.Corrupted if the stored blob cannot be parsed. */
    fun read(): WrappedVaultKey?
    fun write(key: WrappedVaultKey)
    fun delete()
    fun exists(): Boolean
}

/**
 * Stores the wrapped vault key in `noBackupFilesDir`, which Android never includes in
 * cloud backups or device transfers, and writes it atomically so a crash cannot leave
 * a half-written key behind.
 */
@Singleton
class FileVaultKeyStorage @Inject constructor(
    @ApplicationContext context: Context,
) : VaultKeyStorage {

    private val file = AtomicFile(File(File(context.noBackupFilesDir, "vault"), "vault.key"))

    override fun exists(): Boolean = file.baseFile.exists()

    override fun read(): WrappedVaultKey? {
        if (!file.baseFile.exists()) return null
        val bytes = try {
            file.readFully()
        } catch (e: IOException) {
            throw VaultException.Corrupted(e)
        }
        return decode(bytes)
    }

    override fun write(key: WrappedVaultKey) {
        file.baseFile.parentFile?.mkdirs()
        val bytes = encode(key)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: IOException) {
            file.failWrite(stream)
            throw VaultException.KeystoreUnavailable(e)
        }
    }

    override fun delete() {
        file.delete()
    }

    companion object {
        private const val MAGIC = 0x564B5731 // "VKW1"
        private const val FORMAT_VERSION = 1

        fun encode(key: WrappedVaultKey): ByteArray {
            val out = ByteArrayOutputStream()
            DataOutputStream(out).use { data ->
                data.writeInt(MAGIC)
                data.writeByte(FORMAT_VERSION)
                data.writeBoolean(key.authBound)
                data.writeUTF(key.alias)
                data.writeShort(key.box.iv.size)
                data.write(key.box.iv)
                data.writeShort(key.box.ciphertext.size)
                data.write(key.box.ciphertext)
            }
            return out.toByteArray()
        }

        fun decode(bytes: ByteArray): WrappedVaultKey = try {
            DataInputStream(ByteArrayInputStream(bytes)).use { data ->
                if (data.readInt() != MAGIC) throw VaultException.Corrupted()
                if (data.readUnsignedByte() != FORMAT_VERSION) throw VaultException.Corrupted()
                val authBound = data.readBoolean()
                val alias = data.readUTF()
                val ivLength = data.readUnsignedShort()
                if (ivLength !in 12..16) throw VaultException.Corrupted()
                val iv = ByteArray(ivLength).also { data.readFully(it) }
                val ctLength = data.readUnsignedShort()
                if (ctLength !in 16..256) throw VaultException.Corrupted()
                val ciphertext = ByteArray(ctLength).also { data.readFully(it) }
                WrappedVaultKey(alias, authBound, SealedBox(iv, ciphertext))
            }
        } catch (e: IOException) {
            throw VaultException.Corrupted(e)
        }
    }
}
