package com.example.authenticator.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.EncryptionManager
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.data.local.AuthenticatorDatabase
import com.example.authenticator.domain.model.EncryptedSecret
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.model.VaultItemDraft
import com.example.authenticator.domain.model.VaultItemFields
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.domain.usecase.PurgeDeletedUseCase
import com.example.authenticator.testing.FakeClock
import com.example.authenticator.testing.newVault
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VaultItemRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AuthenticatorDatabase
    private lateinit var protector: EncryptionManager
    private lateinit var items: VaultItemRepositoryImpl
    private lateinit var accounts: AccountRepositoryImpl
    private val clock = FakeClock(now = 1_800_000_000_000L)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AuthenticatorDatabase::class.java).build()
        protector = EncryptionManager(newVault().also { it.bootstrap(false) }, SecureRandom())
        items = VaultItemRepositoryImpl(db.vaultItemDao(), protector, clock, Dispatchers.IO)
        accounts = AccountRepositoryImpl(db, db.accountDao(), db.categoryDao(), db.vaultItemDao(), protector, clock, Dispatchers.IO)
    }

    @After
    fun tearDown() = db.close()

    private val fields = VaultItemFields(username = "octocat", password = "correct-horse-battery", url = "https://github.com", notes = "work")

    @Test
    fun fieldsAreStoredOnlyEncrypted() = runBlocking {
        val id = items.add(VaultItemDraft(VaultItemType.LOGIN, "GitHub Login", "brand:github", fields))
        val row = db.vaultItemDao().getById(id)!!
        val stored = String(row.encryptedData, Charsets.ISO_8859_1)
        assertFalse(stored.contains("correct-horse-battery"))
        assertFalse(stored.contains("octocat"))
        assertEquals(12, row.encryptionIv.size)
        assertEquals(fields, items.decryptFields(items.getItem(id)!!))
    }

    @Test
    fun itemCiphertextIsBoundToItsId() = runBlocking<Unit> {
        val a = items.add(VaultItemDraft(VaultItemType.NOTE, "A", "", VaultItemFields(notes = "secret A")))
        val b = items.add(VaultItemDraft(VaultItemType.NOTE, "B", "", VaultItemFields(notes = "secret B")))
        val itemA = items.getItem(a)!!
        val swapped = items.getItem(b)!!.copy(data = EncryptedSecret(itemA.data.ciphertext, itemA.data.iv))
        assertThrows(VaultException.Corrupted::class.java) { items.decryptFields(swapped) }
    }

    @Test
    fun updateFavoriteDeleteRestore() = runBlocking {
        val id = items.add(VaultItemDraft(VaultItemType.CARD, "Visa", "", VaultItemFields(cardNumber = "4111 1111 1111 1111", cvv = "123")))
        items.update(id, VaultItemDraft(VaultItemType.CARD, "Visa Gold", "", VaultItemFields(cardNumber = "4111 1111 1111 1111", cvv = "999")))
        items.setFavorite(id, true)
        val updated = items.getItem(id)!!
        assertEquals("Visa Gold", updated.title)
        assertEquals("999", items.decryptFields(updated).cvv)
        assertEquals(true, updated.isFavorite)

        items.delete(id)
        assertEquals(0, items.observeItems().first().size)
        assertEquals(1, items.observeDeletedItems().first().size)
        items.restore(id)
        assertEquals(1, items.observeItems().first().size)
        items.deleteForever(id)
        assertNull(items.getItem(id))
    }

    @Test
    fun accountsAreSoftDeletedAndPurgedAfter30Days() = runBlocking {
        val id = accounts.addAccount(NewAccount("GitHub", "octo", ByteArray(20) { 1 }, OtpType.TOTP, OtpAlgorithm.SHA1, 6, 30, 0))
        val itemId = items.add(VaultItemDraft(VaultItemType.NOTE, "Note", "", VaultItemFields(notes = "x")))
        accounts.deleteAccount(id)
        items.delete(itemId)
        assertEquals(0, accounts.count())
        assertEquals(2, accounts.countIncludingDeleted())
        assertNotNull("soft-deleted rows keep their data", accounts.getAccount(id))

        // 29 days later: still recoverable.
        PurgeDeletedUseCase(accounts).invoke(clock.now + 29L * 24 * 60 * 60 * 1000)
        assertEquals(1, accounts.observeDeletedAccounts().first().size)

        accounts.restoreAccount(id)
        assertEquals(1, accounts.count())
        accounts.deleteAccount(id)

        // 31 days later: permanently removed.
        PurgeDeletedUseCase(accounts).invoke(clock.now + 31L * 24 * 60 * 60 * 1000)
        assertEquals(0, accounts.countIncludingDeleted())
    }
}
