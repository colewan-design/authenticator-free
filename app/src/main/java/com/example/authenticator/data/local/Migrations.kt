package com.example.authenticator.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit schema migrations. Room is built without a destructive fallback, so a
 * missing migration fails loudly instead of deleting accounts.
 */
object Migrations {
    /** v1 → v2: index on (issuer, accountName) used when looking for duplicate accounts. */
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_accounts_issuer_accountName` ON `accounts` (`issuer`, `accountName`)",
            )
        }
    }

    /** v2 → v3: "Recently Deleted" for accounts and the encrypted password vault. */
    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `deletedAt` INTEGER")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `vault_items` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, `serviceIcon` TEXT NOT NULL, `encryptedData` BLOB NOT NULL, " +
                    "`encryptionIv` BLOB NOT NULL, `isFavorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_items_type` ON `vault_items` (`type`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_items_deletedAt` ON `vault_items` (`deletedAt`)")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}
