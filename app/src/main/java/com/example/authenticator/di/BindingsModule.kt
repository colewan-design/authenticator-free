package com.example.authenticator.di

import com.example.authenticator.core.security.AndroidKeyStoreManager
import com.example.authenticator.core.security.EncryptionManager
import com.example.authenticator.core.security.FileVaultKeyStorage
import com.example.authenticator.core.security.KeyStoreManager
import com.example.authenticator.core.security.SessionSensitiveCache
import com.example.authenticator.core.security.VaultKeyStorage
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.core.utils.SystemClockImpl
import com.example.authenticator.data.repository.AccountRepositoryImpl
import com.example.authenticator.data.repository.BackupRepositoryImpl
import com.example.authenticator.data.repository.CategoryRepositoryImpl
import com.example.authenticator.data.repository.SettingsRepositoryImpl
import com.example.authenticator.data.repository.VaultItemRepositoryImpl
import com.example.authenticator.domain.repository.VaultItemRepository
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.BackupRepository
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.repository.SecretProtector
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.usecase.OtpCodeCache
import com.example.authenticator.features.account.PendingAccountHolder
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    abstract fun bindClock(impl: SystemClockImpl): Clock

    @Binds
    abstract fun bindKeyStoreManager(impl: AndroidKeyStoreManager): KeyStoreManager

    @Binds
    abstract fun bindVaultKeyStorage(impl: FileVaultKeyStorage): VaultKeyStorage

    @Binds
    abstract fun bindSecretProtector(impl: EncryptionManager): SecretProtector

    @Binds
    abstract fun bindAccountRepository(impl: AccountRepositoryImpl): AccountRepository

    @Binds
    abstract fun bindCategoryRepository(impl: CategoryRepositoryImpl): CategoryRepository

    @Binds
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository

    @Binds
    abstract fun bindVaultItemRepository(impl: VaultItemRepositoryImpl): VaultItemRepository

    /** Caches wiped whenever the vault locks. */
    @Multibinds
    abstract fun sessionSensitiveCaches(): Set<SessionSensitiveCache>

    @Binds
    @IntoSet
    abstract fun bindOtpCodeCache(impl: OtpCodeCache): SessionSensitiveCache

    @Binds
    @IntoSet
    abstract fun bindPendingAccountHolder(impl: PendingAccountHolder): SessionSensitiveCache
}
