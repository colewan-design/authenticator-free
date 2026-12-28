package com.example.authenticator.data.backup

import com.example.authenticator.core.security.VaultState
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.di.ApplicationScope
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.repository.VaultItemRepository
import com.example.authenticator.domain.usecase.AutoBackupUseCase
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * "Sync & Backup": keeps an encrypted backup file up to date in a folder the user picked
 * through the Storage Access Framework (which may be a cloud-provider folder such as
 * Google Drive). The app itself never talks to the network.
 *
 * Runs only while the vault is unlocked, and writes only when the data actually changed.
 */
@Singleton
class AutoBackupManager @Inject constructor(
    private val accounts: AccountRepository,
    private val vaultItems: VaultItemRepository,
    private val categories: CategoryRepository,
    private val settings: SettingsRepository,
    private val vault: VaultManager,
    private val autoBackup: AutoBackupUseCase,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private var lastFingerprint: Int? = null
    private var started = false

    @OptIn(FlowPreview::class)
    fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(
                accounts.observeAccounts(),
                vaultItems.observeItems(),
                categories.observeCategories(),
                settings.settings,
                vault.state,
            ) { accountList, items, categoryList, appSettings, vaultState ->
                val fingerprint = listOf(
                    accountList.map { it.id to it.updatedAt },
                    items.map { it.id to it.updatedAt },
                    categoryList,
                    appSettings.backupSelection,
                    appSettings.autoBackupFolder,
                ).hashCode()
                Triple(fingerprint, appSettings.autoBackupEnabled, vaultState == VaultState.Unlocked)
            }
                .debounce(DEBOUNCE_MILLIS)
                .collect { (fingerprint, enabled, unlocked) ->
                    if (enabled && unlocked && fingerprint != lastFingerprint) {
                        if (backupNow() == null) lastFingerprint = fingerprint
                    }
                }
        }
    }

    /** Writes a backup immediately. Returns null on success or an error message. */
    suspend fun backupNow(): String? = mutex.withLock {
        val current = settings.settings.first()
        val folder = current.autoBackupFolder
        if (!current.autoBackupEnabled || folder == null) return@withLock "Automatic backup is off."
        if (!vault.isUnlocked) return@withLock "Unlock the app to back up."
        return@withLock try {
            val uri = autoBackup(folder, current.backupSelection)
            settings.addWrittenFile(uri)
            settings.recordBackup(clock.nowMillis(), null)
            null
        } catch (e: Exception) {
            val message = "The backup folder could not be written. Choose the folder again."
            settings.recordBackup(clock.nowMillis(), message)
            message
        }
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 2_000L
    }
}
