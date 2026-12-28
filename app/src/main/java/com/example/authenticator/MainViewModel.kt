package com.example.authenticator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.VaultState
import com.example.authenticator.core.security.VaultUnavailableReason
import com.example.authenticator.core.utils.SecureWindowController
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.AppSettings
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.domain.usecase.PurgeDeletedUseCase
import com.example.authenticator.domain.usecase.ResetAppUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the root of the UI shows. */
sealed interface AppGate {
    data object Loading : AppGate
    data object Onboarding : AppGate
    data object Locked : AppGate
    data object Ready : AppGate
    data class Recovery(val reason: VaultUnavailableReason) : AppGate
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val vault: VaultManager,
    settingsRepository: SettingsRepository,
    private val accountRepository: AccountRepository,
    appLockManager: AppLockManager,
    secureWindow: SecureWindowController,
    private val resetApp: ResetAppUseCase,
    private val purgeDeleted: PurgeDeletedUseCase,
    private val clock: Clock,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val gate: StateFlow<AppGate> = combine(settings, vault.state) { settings, vaultState ->
        when {
            settings == null -> AppGate.Loading
            vaultState is VaultState.Unavailable -> AppGate.Recovery(vaultState.reason)
            vaultState is VaultState.Locked && vaultState.requiresAuthentication -> AppGate.Locked
            vaultState != VaultState.Unlocked -> AppGate.Loading
            !settings.onboardingCompleted -> AppGate.Onboarding
            else -> AppGate.Ready
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppGate.Loading)

    val concealed: StateFlow<Boolean> = appLockManager.concealed

    /** FLAG_SECURE: on by default, while settings load, and whenever a secret is revealed. */
    val windowSecure: StateFlow<Boolean> = combine(settings, secureWindow.forced) { settings, forced ->
        forced || settings?.screenshotProtection ?: true
    }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _pendingRestore = MutableStateFlow(false)

    /** Set when onboarding asks to restore a backup right away. */
    val pendingRestore: StateFlow<Boolean> = _pendingRestore.asStateFlow()

    private val _resetting = MutableStateFlow(false)
    val resetting: StateFlow<Boolean> = _resetting.asStateFlow()

    init {
        viewModelScope.launch(io) {
            vault.bootstrap(hasEncryptedData = accountRepository.countIncludingDeleted() > 0)
        }
        // Empty "Recently Deleted" of anything older than 30 days once per unlocked session.
        viewModelScope.launch(io) {
            vault.state.collect { state ->
                if (state == VaultState.Unlocked) runCatching { purgeDeleted(clock.nowMillis()) }
            }
        }
    }

    fun retryVault() {
        viewModelScope.launch(io) {
            vault.retryBootstrap(hasEncryptedData = accountRepository.countIncludingDeleted() > 0)
        }
    }

    /** Explicit erase chosen from the recovery screen. */
    fun eraseAndStartOver() {
        if (_resetting.value) return
        _resetting.value = true
        viewModelScope.launch(io) {
            try {
                resetApp()
            } finally {
                _resetting.value = false
            }
        }
    }

    fun requestRestoreAfterOnboarding() {
        _pendingRestore.value = true
    }

    fun consumePendingRestore() {
        _pendingRestore.value = false
    }
}
