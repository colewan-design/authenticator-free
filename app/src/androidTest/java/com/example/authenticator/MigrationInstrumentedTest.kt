package com.example.authenticator

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.authenticator.data.local.AuthenticatorDatabase
import com.example.authenticator.data.local.Migrations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Validates every migration against the exported Room schemas on a real device. */
@RunWith(AndroidJUnit4::class)
class MigrationInstrumentedTest {

    private val dbName = "migration-instrumented.db"

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AuthenticatorDatabase::class.java,
    )

    @Test
    fun migrate1To2() {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO categories (id, name, color, sortOrder) VALUES ('c1', 'Work', '#1565C0', 0)")
            execSQL(
                "INSERT INTO accounts (id, issuer, accountName, encryptedSecret, encryptionIv, otpType, algorithm, digits, " +
                    "period, counter, categoryId, color, icon, isFavorite, sortOrder, createdAt, updatedAt) VALUES " +
                    "('8a5a7f5e-2b4c-4c39-8f63-1d2a3b4c5d6e', 'GitHub', 'octocat', X'0102030405', X'000000000000000000000000', " +
                    "'HOTP', 'SHA256', 8, 30, 12, 'c1', '#00796B', 'code', 1, 3, 100, 200)",
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 2, true, Migrations.MIGRATION_1_2)
        db.query("SELECT issuer, counter, categoryId FROM accounts").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("GitHub", c.getString(0))
            assertEquals(12L, c.getLong(1))
            assertEquals("c1", c.getString(2))
        }
        db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_accounts_issuer_accountName'").use { c ->
            assertTrue(c.moveToFirst())
        }
    }

    @Test
    fun migrate2To3() {
        helper.createDatabase(dbName, 2).apply {
            execSQL(
                "INSERT INTO accounts (id, issuer, accountName, encryptedSecret, encryptionIv, otpType, algorithm, digits, " +
                    "period, counter, categoryId, color, icon, isFavorite, sortOrder, createdAt, updatedAt) VALUES " +
                    "('8a5a7f5e-2b4c-4c39-8f63-1d2a3b4c5d6e', 'GitHub', 'octocat', X'0102030405', X'000000000000000000000000', " +
                    "'TOTP', 'SHA1', 6, 30, 0, NULL, '#00796B', 'letter', 0, 0, 100, 200)",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(dbName, 3, true, Migrations.MIGRATION_2_3)
        db.query("SELECT issuer, deletedAt FROM accounts").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("GitHub", c.getString(0))
            assertTrue(c.isNull(1))
        }
        db.query("SELECT COUNT(*) FROM vault_items").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
    }
}
