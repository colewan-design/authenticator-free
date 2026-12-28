package com.example.authenticator.features.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpLimits
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.VaultState
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.usecase.AccountInput
import com.example.authenticator.domain.usecase.AccountInputErrors
import com.example.authenticator.domain.usecase.AccountInputValidator
import com.example.authenticator.domain.usecase.AccountValidationResult
import com.example.authenticator.domain.usecase.AddAccountUseCase
import com.example.authenticator.domain.usecase.FindDuplicateUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Form state. Kept in the ViewModel only — not in `rememberSaveable` — so the typed
 * secret is never written into saved instance state.
 */
data class ManualEntryState(
    val issuer: String = "",
    val accountName: String = "",
    val secret: String = "",
    val type: OtpType = OtpType.TOTP,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = OtpLimits.DEFAULT_DIGITS,
    val period: String = OtpLimits.DEFAULT_PERIOD_SECONDS.toString(),
    val counter: String = "0",
    val categoryId: UUID? = null,
    val errors: AccountInputErrors = AccountInputErrors(),
    val saving: Boolean = false,
    val duplicateOf: String? = null,
    val saved: Boolean = false,
    val error: String? = null,
) {
    override fun toString(): String = "ManualEntryState(issuer=$issuer, accountName=$accountName, secret=<redacted>)"
}

@HiltViewModel
class ManualEntryViewModel @Inject constructor(
    private val addAccount: AddAccountUseCase,
    private val findDuplicate: FindDuplicateUseCase,
    categoryRepository: CategoryRepository,
    vault: VaultManager,
) : ViewModel() {

    private val _state = MutableStateFlow(ManualEntryState())
    val state: StateFlow<ManualEntryState> = _state.asStateFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var pendingDuplicateAccount: NewAccount? = null

    init {
        // A typed setup key is dropped when the app lock engages (not on a mere app switch,
        // so the key can still be copied from another app).
        viewModelScope.launch {
            vault.state.collect { state ->
                if ((state is VaultState.Locked && state.requiresAuthentication) || state is VaultState.Unavailable) {
                    pendingDuplicateAccount?.wipe()
                    pendingDuplicateAccount = null
                    _state.update { it.copy(secret = "", duplicateOf = null) }
                }
            }
        }
    }

    fun update(transform: ManualEntryState.() -> ManualEntryState) = _state.update { it.transform().copy(error = null) }

    fun save() {
        val current = _state.value
        if (current.saving) return
        val result = AccountInputValidator.validate(
            AccountInput(
                issuer = current.issuer,
                accountName = current.accountName,
                secret = current.secret,
                type = current.type,
                algorithm = current.algorithm,
                digits = current.digits,
                period = current.period,
                counter = current.counter,
            ),
        )
        when (result) {
            is AccountValidationResult.Invalid -> _state.update { it.copy(errors = result.errors) }
            is AccountValidationResult.Valid -> {
                val account = result.account.withCategory(current.categoryId)
                _state.update { it.copy(errors = AccountInputErrors(), saving = true) }
                viewModelScope.launch {
                    val duplicate = try {
                        findDuplicate(account.issuer, account.accountName, account.type, account.secret)
                    } catch (e: VaultException) {
                        null
                    }
                    if (duplicate != null) {
                        pendingDuplicateAccount?.wipe()
                        pendingDuplicateAccount = account
                        _state.update { it.copy(saving = false, duplicateOf = duplicate.displayTitle) }
                    } else {
                        persist(account)
                    }
                }
            }
        }
    }

    fun confirmDuplicate() {
        val account = pendingDuplicateAccount ?: return
        pendingDuplicateAccount = null
        _state.update { it.copy(duplicateOf = null, saving = true) }
        viewModelScope.launch { persist(account) }
    }

    fun dismissDuplicate() {
        pendingDuplicateAccount?.wipe()
        pendingDuplicateAccount = null
        _state.update { it.copy(duplicateOf = null) }
    }

    private suspend fun persist(account: NewAccount) {
        try {
            addAccount(account)
            // Drop the typed key from memory as soon as it is stored.
            _state.update { it.copy(secret = "", saving = false, saved = true) }
        } catch (e: VaultException) {
            _state.update { it.copy(saving = false, error = "The account could not be encrypted. Unlock the app and try again.") }
        }
    }

    override fun onCleared() {
        pendingDuplicateAccount?.wipe()
        _state.update { it.copy(secret = "") }
    }
}

internal fun NewAccount.withCategory(categoryId: UUID?): NewAccount = NewAccount(
    issuer = issuer,
    accountName = accountName,
    secret = secret,
    type = type,
    algorithm = algorithm,
    digits = digits,
    period = period,
    counter = counter,
    categoryId = categoryId,
    color = color,
    icon = icon,
    isFavorite = isFavorite,
)
