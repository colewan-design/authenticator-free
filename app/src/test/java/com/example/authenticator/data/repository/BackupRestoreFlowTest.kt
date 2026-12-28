package com.example.authenticator.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.authenticator.core.crypto.Base32Decoder
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.EncryptionManager
import com.example.authenticator.data.local.AuthenticatorDatabase
import com.example.authenticator.domain.model.BackupContents
import com.example.authenticator.domain.model.BackupEntry
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.DuplicatePolicy
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.repository.BackupRepository
import com.example.authenticator.domain.usecase.AddAccountUseCase
import com.example.authenticator.domain.usecase.FindDuplicateUseCase
import com.example.authenticator.domain.usecase.PreviewBackupUseCase
import com.example.authenticator.domain.usecase.RestoreBackupUseCase
import com.example.authenticator.testing.FakeClock
import com.example.authenticator.testing.newVault
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** End-to-end duplicate handling and ordering through the real repository and Room. */
@RunWith(AndroidJUnit4::class)
class BackupRestoreFlowTest {

    private class FakeBackupRepository(private val contents: () -> BackupContents) : BackupRepository {
        override suspend fun export(
            uri: String,
            password: CharArray,
            categories: List<Category>,
            entries: List<BackupEntry>,
            items: List<com.example.authenticator.domain.model.VaultItemEntry>,
        ) = Unit
        override suspend fun exportToFolder(
            folderUri: String,
            categories: List<Category>,
            entries: List<BackupEntry>,
            items: List<com.example.authenticator.domain.model.VaultItemEntry>,
        ) = folderUri
        override suspend fun read(uri: String, password: CharArray): BackupContents = contents()
        override suspend fun writeText(uri: String, text: String) = Unit
        override suspend fun fileInfo(uri: String) = null
        override suspend fun deleteFile(uri: String) = true
        override suspend fun setAutoBackupPassword(password: CharArray) = Unit
        override suspend fun clearAutoBackupKey() = Unit
        override fun hasAutoBackupKey() = false
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AuthenticatorDatabase
    private lateinit var repository: AccountRepositoryImpl
    private lateinit var categories: CategoryRepositoryImpl
    private lateinit var vaultItems: VaultItemRepositoryImpl
    private lateinit var protector: EncryptionManager

    private val gitHubSecret = Base32Decoder.decode("JBSWY3DPEHPK3PXP")
    private val workId = UUID.randomUUID()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AuthenticatorDatabase::class.java).build()
        val vault = newVault().also { it.bootstrap(false) }
        protector = EncryptionManager(vault, SecureRandom())
        repository = AccountRepositoryImpl(db, db.accountDao(), db.categoryDao(), db.vaultItemDao(), protector, FakeClock(), Dispatchers.IO)
        categories = CategoryRepositoryImpl(db, db.categoryDao(), Dispatchers.IO)
        vaultItems = VaultItemRepositoryImpl(db.vaultItemDao(), protector, FakeClock(), Dispatchers.IO)
    }

    @After
    fun tearDown() = db.close()

    private fun newAccount(issuer: String, name: String, secret: ByteArray) =
        NewAccount(issuer, name, secret.copyOf(), OtpType.TOTP, OtpAlgorithm.SHA1, 6, 30, 0)

    private fun entry(issuer: String, name: String, secret: ByteArray, sortOrder: Int, type: OtpType = OtpType.TOTP, counter: Long = 0, categoryId: UUID? = null) =
        BackupEntry(UUID.randomUUID(), issuer, name, secret.copyOf(), type, OtpAlgorithm.SHA1, 6, 30, counter, categoryId, "#1565C0", "letter", false, sortOrder, 1, 1)

    private fun backup(): BackupContents {
        val personal = Category(UUID.randomUUID(), "Personal", "#AD1457", 1)
        val work = Category(UUID.randomUUID(), "work", "#1565C0", 0) // same name, different id
        return BackupContents(
            exportedAt = 1,
            categories = listOf(work, personal),
            entries = listOf(
                entry("GitHub", "octocat", ByteArray(20) { 7 }, sortOrder = 2, categoryId = work.id), // label duplicate, new secret
                entry("Twitter", "bird", ByteArray(20) { 1 }, sortOrder = 0, categoryId = personal.id),
                entry("Bank", "me", ByteArray(20) { 2 }, sortOrder = 1, type = OtpType.HOTP, counter = 5),
            ),
            invalidEntries = 0,
        )
    }

    private suspend fun seedExisting() {
        db.categoryDao().insert(com.example.authenticator.data.local.entity.CategoryEntity(workId, "Work", "#1565C0", 0))
        AddAccountUseCase(repository).invoke(newAccount("GitHub", "octocat", gitHubSecret))
        AddAccountUseCase(repository).invoke(newAccount("Google", "me@gmail.com", ByteArray(20) { 9 }))
    }

    private fun useCases(contents: () -> BackupContents = ::backup): Pair<PreviewBackupUseCase, RestoreBackupUseCase> {
        val preview = PreviewBackupUseCase(repository, vaultItems, FakeBackupRepository(contents), FindDuplicateUseCase(repository, protector))
        return preview to RestoreBackupUseCase(repository)
    }

    @Test
    fun vaultItemsAreRestoredEncryptedAndDuplicatesHonourPolicy() = runBlocking {
        val existingId = vaultItems.add(
            com.example.authenticator.domain.model.VaultItemDraft(
                com.example.authenticator.domain.model.VaultItemType.LOGIN,
                "GitHub Login",
                "brand:github",
                com.example.authenticator.domain.model.VaultItemFields(username = "old", password = "old-pass"),
            ),
        )
        val fromBackup = { id: UUID, title: String, password: String ->
            com.example.authenticator.domain.model.VaultItemEntry(
                id, com.example.authenticator.domain.model.VaultItemType.LOGIN, title, "",
                com.example.authenticator.domain.model.VaultItemFields(username = "new", password = password), false, 1, 1,
            )
        }
        val contents = {
            BackupContents(
                1, emptyList(), emptyList(), 0,
                items = listOf(fromBackup(existingId, "GitHub Login", "new-pass"), fromBackup(UUID.randomUUID(), "Bank", "bank-pass")),
            )
        }
        val (preview, restore) = useCases(contents)

        val skip = restore(preview("u", "p".toCharArray()), DuplicatePolicy.SKIP)
        assertEquals(1, skip.added)
        assertEquals(1, skip.skipped)
        assertEquals("old-pass", vaultItems.decryptFields(vaultItems.getItem(existingId)!!).password)

        val replace = restore(preview("u", "p".toCharArray()), DuplicatePolicy.REPLACE)
        assertEquals(1, replace.replaced)
        assertEquals("new-pass", vaultItems.decryptFields(vaultItems.getItem(existingId)!!).password)
        // GitHub plus one "Bank" per restore: the fake backup generates a fresh id for it on every read.
        assertEquals(3, vaultItems.getItems().size)
    }

    @Test
    fun previewDetectsDuplicatesAndSkipKeepsExisting() = runBlocking {
        seedExisting()
        val (previewUseCase, restoreUseCase) = useCases()
        val preview = previewUseCase("content://backup", "password".toCharArray())
        assertEquals(1, preview.duplicateCount)
        assertEquals(2, preview.newCount)

        val result = restoreUseCase(preview, DuplicatePolicy.SKIP)
        assertEquals(2, result.added)
        assertEquals(1, result.skipped)
        assertEquals(1, result.categoriesAdded) // "work" reused existing "Work"; "Personal" added

        val all = repository.getAccounts().sortedBy { it.sortOrder }
        assertEquals(listOf("GitHub", "Google", "Twitter", "Bank"), all.map { it.issuer })
        val gitHub = all.first { it.issuer == "GitHub" }
        assertArrayEquals("existing secret kept", gitHubSecret, protector.decrypt(gitHub.id, gitHub.secret))
        val bank = all.first { it.issuer == "Bank" }
        assertEquals(OtpType.HOTP, bank.type)
        assertEquals(5L, bank.counter)
        assertTrue("backup secrets wiped after restore", preview.contents.entries.all { e -> e.secret.all { it == 0.toByte() } })
    }

    @Test
    fun replaceOverwritesTheDuplicateInPlace() = runBlocking {
        seedExisting()
        val originalId = repository.getAccounts().first { it.issuer == "GitHub" }.id
        val (previewUseCase, restoreUseCase) = useCases()
        val result = restoreUseCase(previewUseCase("content://backup", "pw".toCharArray()), DuplicatePolicy.REPLACE)
        assertEquals(1, result.replaced)
        assertEquals(2, result.added)

        val gitHub = repository.getAccount(originalId)!!
        assertArrayEquals(ByteArray(20) { 7 }, protector.decrypt(gitHub.id, gitHub.secret))
        assertEquals(workId, gitHub.categoryId)
        assertEquals(4, repository.count())
    }

    @Test
    fun restoreIntoEmptyAppPreservesOrderAndCategories() = runBlocking {
        val (previewUseCase, restoreUseCase) = useCases()
        val result = restoreUseCase(previewUseCase("content://backup", "pw".toCharArray()), DuplicatePolicy.SKIP)
        assertEquals(3, result.added)
        assertEquals(2, result.categoriesAdded)
        val ordered = repository.getAccounts().sortedBy { it.sortOrder }
        assertEquals(listOf("Twitter", "Bank", "GitHub"), ordered.map { it.issuer })
        assertEquals(listOf(0, 1, 2), ordered.map { it.sortOrder })
        assertEquals(listOf("work", "Personal"), categories.getCategories().map { it.name })
        val twitter = ordered.first()
        assertEquals("Personal", categories.getCategories().first { it.id == twitter.categoryId }.name)
    }
}
