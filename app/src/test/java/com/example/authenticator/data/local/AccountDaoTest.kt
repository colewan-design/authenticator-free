package com.example.authenticator.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.data.local.entity.AccountEntity
import com.example.authenticator.data.local.entity.CategoryEntity
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountDaoTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AuthenticatorDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AuthenticatorDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(type: OtpType = OtpType.HOTP, counter: Long = 0, sortOrder: Int = 0, categoryId: UUID? = null) = AccountEntity(
        id = UUID.randomUUID(),
        issuer = "Issuer",
        accountName = "name",
        encryptedSecret = byteArrayOf(1, 2, 3),
        encryptionIv = ByteArray(12),
        otpType = type,
        algorithm = OtpAlgorithm.SHA1,
        digits = 6,
        period = 30,
        counter = counter,
        categoryId = categoryId,
        color = "#00796B",
        icon = "letter",
        isFavorite = false,
        sortOrder = sortOrder,
        createdAt = 1,
        updatedAt = 1,
    )

    @Test
    fun incrementsHotpCounterAtomically() = runBlocking {
        val account = entity(counter = 5)
        db.accountDao().insert(account)
        assertEquals(6L, db.accountDao().incrementCounter(account.id, 100))
        assertEquals(7L, db.accountDao().incrementCounter(account.id, 200))
        val stored = db.accountDao().getById(account.id)!!
        assertEquals(7L, stored.counter)
        assertEquals(200L, stored.updatedAt)
    }

    @Test
    fun concurrentIncrementsAreNotLost() = runBlocking {
        val account = entity()
        db.accountDao().insert(account)
        (1..50).map { async(Dispatchers.IO) { db.accountDao().incrementCounter(account.id, it.toLong()) } }.awaitAll()
        assertEquals(50L, db.accountDao().getById(account.id)!!.counter)
    }

    @Test
    fun totpAccountsNeverGetACounterIncrement() = runBlocking {
        val totp = entity(type = OtpType.TOTP)
        db.accountDao().insert(totp)
        assertNull(db.accountDao().incrementCounter(totp.id, 1))
        assertEquals(0L, db.accountDao().getById(totp.id)!!.counter)
        assertNull(db.accountDao().incrementCounter(UUID.randomUUID(), 1))
    }

    @Test
    fun reorderUpdatesSortOrderInOneTransaction() = runBlocking {
        val a = entity(sortOrder = 0)
        val b = entity(sortOrder = 1)
        val c = entity(sortOrder = 2)
        listOf(a, b, c).forEach { db.accountDao().insert(it) }
        db.accountDao().reorder(listOf(c.id, a.id, b.id))
        assertEquals(listOf(c.id, a.id, b.id), db.accountDao().observeAll().first().map { it.id })
    }

    @Test
    fun deletingACategoryKeepsItsAccounts() = runBlocking {
        val category = CategoryEntity(UUID.randomUUID(), "Work", "#1565C0", 0)
        db.categoryDao().insert(category)
        val account = entity(categoryId = category.id)
        db.accountDao().insert(account)
        db.categoryDao().delete(category.id)
        val stored = db.accountDao().getById(account.id)
        assertEquals(account.id, stored?.id)
        assertNull(stored?.categoryId)
    }

    @Test
    fun hotpCounterSurvivesDatabaseReopen() = runBlocking<Unit> {
        val name = "hotp-persistence-${UUID.randomUUID()}.db"
        val account = entity(counter = 41)
        Room.databaseBuilder(context, AuthenticatorDatabase::class.java, name).build().also { first ->
            first.accountDao().insert(account)
            first.accountDao().incrementCounter(account.id, 1)
            first.close()
        }
        val reopened = Room.databaseBuilder(context, AuthenticatorDatabase::class.java, name)
            .addMigrations(*Migrations.ALL)
            .build()
        assertEquals(42L, reopened.accountDao().getById(account.id)!!.counter)
        reopened.close()
        context.deleteDatabase(name)
    }
}
