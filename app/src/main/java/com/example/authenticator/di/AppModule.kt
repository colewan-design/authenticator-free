package com.example.authenticator.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.example.authenticator.core.security.BackupCrypto
import com.example.authenticator.data.local.AuthenticatorDatabase
import com.example.authenticator.data.local.Migrations
import com.example.authenticator.data.local.dao.AccountDao
import com.example.authenticator.data.local.dao.CategoryDao
import com.example.authenticator.data.local.dao.VaultItemDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.security.SecureRandom
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AuthenticatorDatabase =
        Room.databaseBuilder(context, AuthenticatorDatabase::class.java, AuthenticatorDatabase.NAME)
            .addMigrations(*Migrations.ALL)
            // No destructive fallback: an unknown schema must never silently wipe accounts.
            .build()

    @Provides
    fun provideAccountDao(database: AuthenticatorDatabase): AccountDao = database.accountDao()

    @Provides
    fun provideCategoryDao(database: AuthenticatorDatabase): CategoryDao = database.categoryDao()

    @Provides
    fun provideVaultItemDao(database: AuthenticatorDatabase): VaultItemDao = database.vaultItemDao()

    @Provides
    @Singleton
    fun provideDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }

    @Provides
    @Singleton
    fun provideSecureRandom(): SecureRandom = SecureRandom()

    @Provides
    @Singleton
    fun provideBackupCrypto(random: SecureRandom): BackupCrypto = BackupCrypto(random)
}
