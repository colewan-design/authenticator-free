package com.example.authenticator.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.authenticator.data.local.dao.AccountDao
import com.example.authenticator.data.local.dao.CategoryDao
import com.example.authenticator.data.local.dao.VaultItemDao
import com.example.authenticator.data.local.entity.AccountEntity
import com.example.authenticator.data.local.entity.CategoryEntity
import com.example.authenticator.data.local.entity.VaultItemEntity

@Database(
    entities = [AccountEntity::class, CategoryEntity::class, VaultItemEntity::class],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AuthenticatorDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun vaultItemDao(): VaultItemDao

    companion object {
        const val NAME = "authenticator.db"
    }
}
