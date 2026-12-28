package com.example.authenticator.features.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.domain.model.AccountAppearance
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.model.NewAccount
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.usecase.AccountInputValidator
import com.example.authenticator.domain.usecase.AddAccountUseCase
import com.example.authenticator.domain.usecase.FindDuplicateUseCase
import com.example.authenticator.ui.components.BrandCatalog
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

/** One account in a multi-account import (Google Authenticator transfer). */
data class ImportRow(
    val index: Int,
    val issuer: String,
    val accountName: String,
    val type: OtpType,
    val digits: Int,
    val duplicateOf: String?,
    val selected: Boolean,
)

data class ConfirmAccountState(
    val available: Boolean = false,
    val issuer: String = "",
    val accountName: String = "",
    val type: OtpType = OtpType.TOTP,
    val algorithm: OtpAlgorithm = OtpAlgorithm.SHA1,
    val digits: Int = 6,
    val period: Int = 30,
    val counter: Long = 0,
    val categoryId: UUID? = null,
    val duplicateOf: String? = null,
    val nameError: String? = null,
    val saving: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null,
    /** Multi-account import (non-empty when the code contained several accounts). */
    val rows: List<ImportRow> = emptyList(),
    val skipped: Int = 0,
    val batchLabel: String? = null,
) {
    val isBatch: Boolean get() = rows.isNotEmpty()
}

/** Shows scanned or imported accounts for review before anything is stored. */
@HiltViewModel
class ConfirmAccountViewModel @Inject constructor(
    private val pendingAccount: PendingAccountHolder,
    private val addAccount: AddAccountUseCase,
    private val findDuplicate: FindDuplicateUseCase,
    categoryRepository: CategoryRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ConfirmAccountState())
    val state: StateFlow<ConfirmAccountState> = _state.asStateFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        val import = pendingAccount.peekImport()
        if (import != null && import.accounts.isNotEmpty()) {
            val first = import.accounts.first()
            val batch = import.accounts.size > 1 || import.fromGoogleAuthenticator
            _state.value = ConfirmAccountState(
                available = true,
                issuer = first.issuer,
                accountName = first.accountName,
                type = first.type,
                algorithm = first.algorithm,
                digits = first.digits,
                period = first.periodSeconds,
                counter = first.counter,
                rows = if (batch) {
                    import.accounts.mapIndexed { i, a -> ImportRow(i, a.issuer, a.accountName, a.type, a.digits, null, true) }
                } else {
                    emptyList()
                },
                skipped = import.skipped,
                batchLabel = if (import.batchSize > 1) "Code ${import.batchIndex + 1} of ${import.batchSize}" else null,
            )
            viewModelScope.launch {
                try {
                    val duplicates = import.accounts.map { a ->
                        findDuplicate(a.issuer, a.accountName, a.type, a.secret)?.displayTitle
                    }
                    _state.update { s ->
                        s.copy(
                            duplicateOf = duplicates.firstOrNull(),
                            rows = s.rows.map { row ->
                                val dup = duplicates.getOrNull(row.index)
                                row.copy(duplicateOf = dup, selected = dup == null)
                            },
                        )
                    }
                } catch (e: VaultException) {
                    // Duplicate hints are optional.
                }
            }
        }
    }

    fun onIssuerChange(value: String) = _state.update { it.copy(issuer = value, nameError = null) }
    fun onAccountNameChange(value: String) = _state.update { it.copy(accountName = value, nameError = null) }
    fun onCategoryChange(id: UUID?) = _state.update { it.copy(categoryId = id) }
    fun onRowToggle(index: Int) = _state.update { s ->
        s.copy(rows = s.rows.map { if (it.index == index) it.copy(selected = !it.selected) else it })
    }

    fun save() {
        val current = _state.value
        if (current.saving) return
        val import = pendingAccount.peekImport()
        if (import == null || import.accounts.isEmpty()) {
            // The scanned secret is wiped whenever the app locks or leaves the foreground.
            _state.update {
                it.copy(available = false, error = "The scanned code was cleared for your security. Scan it again.")
            }
            return
        }
        val toAdd: List<NewAccount>
        if (current.isBatch) {
            toAdd = current.rows.filter { it.selected }.map { row -> import.accounts[row.index].toNewAccount(null, null, current.categoryId) }
            if (toAdd.isEmpty()) {
                _state.update { it.copy(error = "Select at least one account.") }
                return
            }
        } else {
            val issuer = current.issuer.trim()
            val accountName = current.accountName.trim()
            if (issuer.isEmpty() && accountName.isEmpty()) {
                _state.update { it.copy(nameError = "Enter an account name or issuer.") }
                return
            }
            if (issuer.length > AccountInputValidator.MAX_FIELD_LENGTH || accountName.length > AccountInputValidator.MAX_FIELD_LENGTH) {
                _state.update { it.copy(nameError = "Use at most ${AccountInputValidator.MAX_FIELD_LENGTH} characters.") }
                return
            }
            toAdd = listOf(import.accounts.first().toNewAccount(issuer, accountName, current.categoryId))
        }
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                toAdd.forEach { addAccount(it) }
                pendingAccount.clear()
                _state.update { it.copy(saving = false, finished = true) }
            } catch (e: VaultException) {
                toAdd.forEach { it.wipe() }
                _state.update { it.copy(saving = false, error = "The account could not be encrypted. Unlock the app and try again.") }
            }
        }
    }

    fun cancel() {
        pendingAccount.clear()
        _state.update { it.copy(finished = true) }
    }

    override fun onCleared() {
        // Leaving the screen in any way discards the scanned secrets.
        pendingAccount.clear()
    }
}

private fun com.example.authenticator.core.crypto.OtpAuthData.toNewAccount(
    issuerOverride: String?,
    accountOverride: String?,
    categoryId: UUID?,
): NewAccount {
    val issuer = issuerOverride ?: this.issuer
    val accountName = accountOverride ?: this.accountName
    val brand = BrandCatalog.match(issuer.ifBlank { accountName })
    return NewAccount(
        issuer = issuer,
        accountName = accountName,
        secret = secret.copyOf(),
        type = type,
        algorithm = algorithm,
        digits = digits,
        period = periodSeconds,
        counter = counter,
        categoryId = categoryId,
        color = AccountAppearance.defaultColorFor(issuer.ifBlank { accountName }),
        icon = brand?.let(BrandCatalog::iconValue) ?: AccountAppearance.DEFAULT_ICON,
    )
}
