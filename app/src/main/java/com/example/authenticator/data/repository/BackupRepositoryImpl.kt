package com.example.authenticator.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.core.util.AtomicFile
import com.example.authenticator.core.security.AesGcm
import com.example.authenticator.core.security.BackupCrypto
import com.example.authenticator.core.security.BackupException
import com.example.authenticator.core.security.SealedBox
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.data.backup.BackupCodec
import com.example.authenticator.di.DefaultDispatcher
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.BackupContents
import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.VaultItemEntry
import com.example.authenticator.domain.repository.BackupRepository
import com.example.authenticator.domain.repository.StoredFileInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

@Singleton
class BackupRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val crypto: BackupCrypto,
    private val vault: VaultManager,
    private val random: SecureRandom,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) : BackupRepository {

    private val autoKeyFile = AtomicFile(File(File(context.noBackupFilesDir, "vault"), "autobackup.key"))

    override suspend fun export(
        uri: String,
        password: CharArray,
        categories: List<Category>,
        entries: List<BackupEntry>,
        items: List<VaultItemEntry>,
    ) {
        val payload = BackupCodec.encode(categories, entries, clock.nowMillis(), items)
        val encrypted = try {
            withContext(cpu) { crypto.encrypt(payload, password) }
        } finally {
            payload.fill(0)
        }
        withContext(io) { openOutput(uri.toUri()).use { it.write(encrypted) } }
    }

    override suspend fun exportToFolder(
        folderUri: String,
        categories: List<Category>,
        entries: List<BackupEntry>,
        items: List<VaultItemEntry>,
    ): String {
        val key = loadAutoKey() ?: throw IOException("Automatic backup is not set up")
        val payload = BackupCodec.encode(categories, entries, clock.nowMillis(), items)
        val encrypted = try {
            withContext(cpu) { crypto.encryptWithKey(payload, key.key, key.salt, key.iterations) }
        } finally {
            payload.fill(0)
            key.key.fill(0)
        }
        return withContext(io) {
            val target = findOrCreateInTree(folderUri.toUri(), AUTO_BACKUP_FILE_NAME)
            openOutput(target).use { it.write(encrypted) }
            target.toString()
        }
    }

    override suspend fun read(uri: String, password: CharArray): BackupContents {
        val bytes = withContext(io) { readLimited(uri.toUri()) }
        val plaintext = withContext(cpu) { crypto.decrypt(bytes, password) }
        try {
            return BackupCodec.decode(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    override suspend fun writeText(uri: String, text: String) = withContext(io) {
        openOutput(uri.toUri()).use { it.write(text.toByteArray(StandardCharsets.UTF_8)) }
    }

    override suspend fun fileInfo(uri: String): StoredFileInfo? = withContext(io) {
        try {
            context.contentResolver.query(
                uri.toUri(),
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val name = cursor.getString(0) ?: return@use null
                val size = if (cursor.isNull(1)) null else cursor.getLong(1)
                StoredFileInfo(uri, name, size)
            }
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: UnsupportedOperationException) {
            null
        }
    }

    override suspend fun deleteFile(uri: String): Boolean = withContext(io) {
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri.toUri())
        } catch (e: FileNotFoundException) {
            true
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        } catch (e: UnsupportedOperationException) {
            false
        }
    }

    override suspend fun setAutoBackupPassword(password: CharArray) {
        val salt = crypto.newSalt()
        val iterations = BackupCrypto.DEFAULT_ITERATIONS
        val key = withContext(cpu) { crypto.deriveKey(password, salt, iterations) }
        val blob = ByteBuffer.allocate(salt.size + 4 + key.size).put(salt).putInt(iterations).put(key).array()
        try {
            val box = vault.withVaultKey { vk -> AesGcm.encrypt(vk, blob, AUTO_KEY_AAD, random) }
            withContext(io) {
                autoKeyFile.baseFile.parentFile?.mkdirs()
                val stream = autoKeyFile.startWrite()
                try {
                    stream.write(box.iv)
                    stream.write(box.ciphertext)
                    autoKeyFile.finishWrite(stream)
                } catch (e: IOException) {
                    autoKeyFile.failWrite(stream)
                    throw e
                }
            }
        } finally {
            key.fill(0)
            blob.fill(0)
        }
    }

    override suspend fun clearAutoBackupKey() = withContext(io) { autoKeyFile.delete() }

    override fun hasAutoBackupKey(): Boolean = autoKeyFile.baseFile.exists()

    private class AutoKey(val salt: ByteArray, val iterations: Int, val key: ByteArray)

    private suspend fun loadAutoKey(): AutoKey? {
        val bytes = withContext(io) {
            if (!autoKeyFile.baseFile.exists()) null else autoKeyFile.readFully()
        } ?: return null
        if (bytes.size <= AesGcm.IV_BYTES) throw VaultException.Corrupted()
        val box = SealedBox(bytes.copyOfRange(0, AesGcm.IV_BYTES), bytes.copyOfRange(AesGcm.IV_BYTES, bytes.size))
        val blob = vault.withVaultKey { vk -> AesGcm.decrypt(vk, box, AUTO_KEY_AAD) }
        try {
            val buffer = ByteBuffer.wrap(blob)
            val salt = ByteArray(BackupCrypto.SALT_BYTES).also { buffer.get(it) }
            val iterations = buffer.int
            val key = ByteArray(BackupCrypto.KEY_BITS / 8).also { buffer.get(it) }
            return AutoKey(salt, iterations, key)
        } finally {
            blob.fill(0)
        }
    }

    private fun findOrCreateInTree(tree: Uri, name: String): Uri {
        val resolver = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == name) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
                }
            }
        }
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
        return DocumentsContract.createDocument(resolver, parent, BackupCrypto.MIME_TYPE, name)
            ?: throw IOException("Unable to create the backup file")
    }

    /** Truncating write; some document providers only support plain "w". */
    private fun openOutput(uri: Uri): OutputStream {
        val resolver = context.contentResolver
        return try {
            resolver.openOutputStream(uri, "wt")
        } catch (e: FileNotFoundException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } ?: resolver.openOutputStream(uri, "w") ?: throw IOException("Unable to open the destination file")
    }

    private fun readLimited(uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Unable to open the file")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > BackupCrypto.MAX_FILE_BYTES) throw BackupException(BackupException.Reason.TOO_LARGE)
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }

    companion object {
        const val AUTO_BACKUP_FILE_NAME = "Authenticator-backup.otpbackup"
        private val AUTO_KEY_AAD = "auto-backup-key-v1".toByteArray(StandardCharsets.UTF_8)
    }
}
