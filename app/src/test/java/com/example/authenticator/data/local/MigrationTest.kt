package com.example.authenticator.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * JVM migration test: builds a database exactly as schema version 1 defined it (from the
 * exported `1.json`), then lets Room open it with the production migrations. Room
 * validates the migrated schema against version 2 and fails on any mismatch.
 *
 * The same migration is also verified with MigrationTestHelper in the instrumented
 * test suite (`androidTest/.../MigrationInstrumentedTest`).
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-test.db"

    @Before
    fun setUp() {
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    private fun createVersion1Database() {
        val schema = File("schemas/com.example.authenticator.data.local.AuthenticatorDatabase/1.json")
            .takeIf { it.exists() }
            ?: File("app/schemas/com.example.authenticator.data.local.AuthenticatorDatabase/1.json")
        val database = JSONObject(schema.readText()).getJSONObject("database")
        assertEquals(1, database.getInt("version"))

        val file = context.getDatabasePath(dbName).also { it.parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = database.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = database.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '${database.getString("identityHash")}')",
            )
            db.execSQL("INSERT INTO categories (id, name, color, sortOrder) VALUES ('11111111-1111-1111-1111-111111111111', 'Work', '#1565C0', 0)")
            db.execSQL(
                "INSERT INTO accounts (id, issuer, accountName, encryptedSecret, encryptionIv, otpType, algorithm, digits, " +
                    "period, counter, categoryId, color, icon, isFavorite, sortOrder, createdAt, updatedAt) VALUES " +
                    "('8a5a7f5e-2b4c-4c39-8f63-1d2a3b4c5d6e', 'GitHub', 'octocat', X'0102030405', X'000000000000000000000000', " +
                    "'HOTP', 'SHA256', 8, 30, 12, '11111111-1111-1111-1111-111111111111', '#00796B', 'code', 1, 3, 100, 200)",
            )
            db.version = 1
        }
    }

    @Test
    fun migratesVersion1ThroughVersion3PreservingData() = runBlocking<Unit> {
        createVersion1Database()

        val room = Room.databaseBuilder(context, AuthenticatorDatabase::class.java, dbName)
            .addMigrations(*Migrations.ALL)
            .build()
        try {
            val account = room.accountDao().getAll().single()
            assertEquals("GitHub", account.issuer)
            assertEquals("octocat", account.accountName)
            assertEquals(12L, account.counter)
            assertEquals(8, account.digits)
            assertEquals(3, account.sortOrder)
            assertTrue(account.isFavorite)
            assertTrue(account.encryptedSecret.contentEquals(byteArrayOf(1, 2, 3, 4, 5)))
            assertEquals("Work", room.categoryDao().getAll().single().name)

            room.openHelper.readableDatabase
                .query("SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_accounts_issuer_accountName'")
                .use { cursor -> assertTrue("v2 index must exist", cursor.moveToFirst()) }
            // v3: soft delete column and the password vault table.
            assertEquals(null, account.deletedAt)
            assertEquals(0, room.vaultItemDao().countAll())
            assertEquals(3, room.openHelper.readableDatabase.version)
        } finally {
            room.close()
        }
    }
}
