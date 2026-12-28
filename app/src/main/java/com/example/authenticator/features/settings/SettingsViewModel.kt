package com.example.authenticator.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.authenticator.BuildConfig
import com.example.authenticator.core.security.AppBiometricManager
import com.example.authenticator.core.security.AuthCapability
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.utils.ClockInfo
import com.example.authenticator.core.utils.ClockInfoProvider
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.model.AppSettings
import com.example.authenticator.domain.model.LockTimeout
import com.example.authenticator.domain.model.ThemeMode
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.usecase.ResetAppUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val lockEnabled: Boolean = false,
    val capability: AuthCapability = AuthCapability.NOT_AVAILABLE,
    val busy: Boolean = false,
    val message: String? = null,
    val version: String = BuildConfig.VERSION_NAME,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val appLock: AppLockController,
    private val biometric: AppBiometricManager,
    private val clockInfoProvider: ClockInfoProvider,
    private val resetApp: ResetAppUseCase,
    vault: VaultManager,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    private val transient = MutableStateFlow(SettingsUiState())

    val state: StateFlow<SettingsUiState> = combine(settingsRepository.settings, vault.authBound, transient) { settings, lock, t ->
        t.copy(settings = settings, lockEnabled = lock)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        refreshCapability()
    }

    fun refreshCapability() = transient.update { it.copy(capability = biometric.capability()) }

    fun setTheme(mode: ThemeMode) = launch { settingsRepository.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = launch { settingsRepository.setDynamicColor(enabled) }
    fun setLockTimeout(timeout: LockTimeout) = launch { settingsRepository.setLockTimeout(timeout) }
    fun setScreenshotProtection(enabled: Boolean) = launch { settingsRepository.setScreenshotProtection(enabled) }
    fun setSortOrder(order: AccountSortOrder) = launch { settingsRepository.setSortOrder(order) }

    fun clockInfo(): ClockInfo = clockInfoProvider.current()

    /** Step 1 of enabling the lock. [onReady] is called on success so the UI can show BiometricPrompt. */
    fun prepareAppLock(onReady: () -> Unit) {
        transient.update { it.copy(busy = true) }
        viewModelScope.launch {
            val error = appLock.prepareEnable()
            transient.update { it.copy(busy = false, message = error) }
            if (error == null) onReady()
        }
    }

    fun completeAppLock() = runLockChange("App lock turned on.") { appLock.completeEnable() }

    fun cancelAppLock() = launch { appLock.cancelEnable() }

    fun disableAppLock() = runLockChange("App lock turned off.") { appLock.disable() }

    fun resetAllData() {
        transient.update { it.copy(busy = true) }
        viewModelScope.launch {
            withContext(io) { resetApp() }
            transient.update { it.copy(busy = false) }
        }
    }

    fun consumeMessage() = transient.update { it.copy(message = null) }

    fun showMessage(text: String) = transient.update { it.copy(message = text) }

    private fun runLockChange(success: String, action: suspend () -> String?) {
        transient.update { it.copy(busy = true) }
        viewModelScope.launch {
            val error = action()
            transient.update { it.copy(busy = false, message = error ?: success) }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
