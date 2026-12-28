package com.example.authenticator.features.account

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.UnlockResult
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.VaultState
import com.example.authenticator.core.utils.QrCodeRenderer
import com.example.authenticator.di.DefaultDispatcher
import com.example.authenticator.di.IoDispatcher
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.AccountMetadata
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.usecase.AccountInputValidator
import com.example.authenticator.domain.usecase.RevealSecretUseCase
import com.example.authenticator.navigation.EditAccountRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A revealed secret on screen. Cleared automatically after [EditAccountViewModel.REVEAL_MILLIS]. */
class RevealedSecretUi(val base32: String, val qr: ImageBitmap) {
    override fun toString(): String = "RevealedSecretUi(<redacted>)"
}

data class EditAccountState(
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val issuer: String = "",
    val accountName: String = "",
    val categoryId: UUID? = null,
    val color: String = "",
    val icon: String = "",
    val isFavorite: Boolean = false,
    val type: OtpType = OtpType.TOTP,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val counterText: String = "0",
    val nameError: String? = null,
    val counterError: String? = null,
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val deleted: Boolean = false,
    val revealed: RevealedSecretUi? = null,
    val message: String? = null,
)

@HiltViewModel
class EditAccountViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val accountRepository: AccountRepository,
    categoryRepository: CategoryRepository,
    private val revealSecret: RevealSecretUseCase,
    private val vault: VaultManager,
    @IoDispatcher private val io: CoroutineDispatcher,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) : ViewModel() {

    private val accountId: UUID? = runCatching {
        UUID.fromString(savedStateHandle.toRoute<EditAccountRoute>().accountId)
    }.getOrNull()

    private var original: Account? = null
    private var hideJob: Job? = null

    private val _state = MutableStateFlow(EditAccountState())
    val state: StateFlow<EditAccountState> = _state.asStateFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // A revealed secret never outlives the unlocked session.
        viewModelScope.launch {
            vault.state.collect { if (it != VaultState.Unlocked) hide() }
        }
        viewModelScope.launch {
            val account = accountId?.let { accountRepository.getAccount(it) }
            if (account == null) {
                _state.value = EditAccountState(loaded = true, missing = true)
                return@launch
            }
            original = account
            _state.value = EditAccountState(
                loaded = true,
                issuer = account.issuer,
                accountName = account.accountName,
                categoryId = account.categoryId,
                color = account.color,
                icon = account.icon,
                isFavorite = account.isFavorite,
                type = account.type,
                algorithm = account.algorithm,
                digits = account.digits,
                period = account.period,
                counterText = account.counter.toString(),
            )
        }
    }

    fun edit(transform: EditAccountState.() -> EditAccountState) =
        _state.update { it.transform().copy(dirty = true, nameError = null, counterError = null) }

    fun save() {
        val account = original ?: return
        val current = _state.value
        val issuer = current.issuer.trim()
        val accountName = current.accountName.trim()
        val nameError = when {
            issuer.isEmpty() && accountName.isEmpty() -> "Enter an account name or issuer."
            issuer.length > AccountInputValidator.MAX_FIELD_LENGTH ||
                accountName.length > AccountInputValidator.MAX_FIELD_LENGTH ->
                "Use at most ${AccountInputValidator.MAX_FIELD_LENGTH} characters."
            else -> null
        }
        val counter = current.counterText.toLongOrNull()
        val counterError = if (account.type == OtpType.HOTP && (counter == null || counter < 0)) {
            "Enter a whole number of 0 or more."
        } else {
            null
        }
        if (nameError != null || counterError != null) {
            _state.update { it.copy(nameError = nameError, counterError = counterError) }
            return
        }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            accountRepository.updateMetadata(
                account.id,
                AccountMetadata(issuer, accountName, current.categoryId, current.color, current.icon, current.isFavorite),
            )
            if (account.type == OtpType.HOTP && counter != null && counter != account.counter) {
                accountRepository.setCounter(account.id, counter)
            }
            original = accountRepository.getAccount(account.id)
            _state.update { it.copy(saving = false, dirty = false, message = "Changes saved.") }
        }
    }

    fun delete() {
        val account = original ?: return
        viewModelScope.launch {
            accountRepository.deleteAccount(account.id)
            hide()
            _state.update { it.copy(deleted = true) }
        }
    }

    /** Call only after BiometricPrompt reported success. */
    fun revealAfterAuthentication() {
        val account = original ?: return
        viewModelScope.launch {
            val verified = withContext(io) { vault.verifyRecentAuthentication() }
            if (verified != UnlockResult.Success) {
                _state.update { it.copy(message = "Authentication could not be confirmed. Try again.") }
                return@launch
            }
            try {
                val revealed = withContext(cpu) {
                    val secret = revealSecret(account)
                    RevealedSecretUi(secret.base32, QrCodeRenderer.render(secret.uri).asImageBitmap())
                }
                _state.update { it.copy(revealed = revealed) }
                hideJob?.cancel()
                hideJob = launch {
                    delay(REVEAL_MILLIS)
                    hide()
                }
            } catch (e: VaultException) {
                _state.update { it.copy(message = "The secret could not be decrypted.") }
            }
        }
    }

    fun hide() {
        hideJob?.cancel()
        hideJob = null
        _state.update { it.copy(revealed = null) }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    override fun onCleared() {
        hide()
    }

    companion object {
        const val REVEAL_MILLIS = 60_000L
    }
}
