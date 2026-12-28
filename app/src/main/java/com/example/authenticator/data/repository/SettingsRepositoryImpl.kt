package com.example.authenticator.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.model.AppSettings
import com.example.authenticator.domain.model.BackupSelection
import com.example.authenticator.domain.model.LockTimeout
import com.example.authenticator.domain.model.ThemeMode
import com.example.authenticator.domain.repository.SettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Non-sensitive preferences. No secrets, codes or passwords are ever stored here. */
@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            AppSettings(
                themeMode = prefs[THEME].toEnum(ThemeMode.SYSTEM),
                dynamicColor = prefs[DYNAMIC_COLOR] ?: false,
                lockTimeout = prefs[LOCK_TIMEOUT].toEnum(LockTimeout.DEFAULT),
                screenshotProtection = prefs[SCREENSHOT_PROTECTION] ?: true,
                sortOrder = prefs[SORT_ORDER].toEnum(AccountSortOrder.CUSTOM),
                onboardingCompleted = prefs[ONBOARDING_COMPLETED] ?: false,
                showTwoFaGuide = prefs[SHOW_2FA_GUIDE] ?: false,
                backupSelection = BackupSelection.fromKeys(prefs[BACKUP_SELECTION]),
                autoBackupEnabled = prefs[AUTO_BACKUP_ENABLED] ?: false,
                autoBackupFolder = prefs[AUTO_BACKUP_FOLDER],
                lastBackupAt = prefs[LAST_BACKUP_AT] ?: 0L,
                lastAutoBackupError = prefs[LAST_BACKUP_ERROR],
                writtenFiles = prefs[WRITTEN_FILES] ?: emptySet(),
            )
        }
        .distinctUntilChanged()

    override suspend fun setThemeMode(mode: ThemeMode) = put(THEME, mode.name)
    override suspend fun setDynamicColor(enabled: Boolean) = put(DYNAMIC_COLOR, enabled)
    override suspend fun setLockTimeout(timeout: LockTimeout) = put(LOCK_TIMEOUT, timeout.name)
    override suspend fun setScreenshotProtection(enabled: Boolean) = put(SCREENSHOT_PROTECTION, enabled)
    override suspend fun setSortOrder(order: AccountSortOrder) = put(SORT_ORDER, order.name)
    override suspend fun setOnboardingCompleted(completed: Boolean) = put(ONBOARDING_COMPLETED, completed)
    override suspend fun setShowTwoFaGuide(show: Boolean) = put(SHOW_2FA_GUIDE, show)
    override suspend fun setBackupSelection(selection: BackupSelection) = put(BACKUP_SELECTION, selection.toKeys())

    override suspend fun setAutoBackup(enabled: Boolean, folder: String?) {
        dataStore.edit {
            it[AUTO_BACKUP_ENABLED] = enabled
            if (folder != null) it[AUTO_BACKUP_FOLDER] = folder else it.remove(AUTO_BACKUP_FOLDER)
            if (!enabled) it.remove(LAST_BACKUP_ERROR)
        }
    }

    override suspend fun recordBackup(at: Long, error: String?) {
        dataStore.edit {
            if (error == null) {
                it[LAST_BACKUP_AT] = at
                it.remove(LAST_BACKUP_ERROR)
            } else {
                it[LAST_BACKUP_ERROR] = error
            }
        }
    }

    override suspend fun addWrittenFile(uri: String) {
        dataStore.edit { it[WRITTEN_FILES] = (it[WRITTEN_FILES] ?: emptySet()) + uri }
    }

    override suspend fun removeWrittenFile(uri: String) {
        dataStore.edit { it[WRITTEN_FILES] = (it[WRITTEN_FILES] ?: emptySet()) - uri }
    }

    override suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val LOCK_TIMEOUT = stringPreferencesKey("lock_timeout")
        val SCREENSHOT_PROTECTION = booleanPreferencesKey("screenshot_protection")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val SHOW_2FA_GUIDE = booleanPreferencesKey("show_2fa_guide")
        val BACKUP_SELECTION = stringSetPreferencesKey("backup_selection")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val AUTO_BACKUP_FOLDER = stringPreferencesKey("auto_backup_folder")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_BACKUP_ERROR = stringPreferencesKey("last_backup_error")
        val WRITTEN_FILES = stringSetPreferencesKey("written_files")
    }
}
