package com.example.authenticator.features.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.utils.OtpTicker
import com.example.authenticator.core.utils.SecureClipboard
import com.example.authenticator.di.DefaultDispatcher
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.usecase.AccountSorter
import com.example.authenticator.domain.usecase.GenerateOtpCodesUseCase
import com.example.authenticator.domain.usecase.IncrementHotpCounterUseCase
import com.example.authenticator.features.account.PendingAccountHolder
import com.example.authenticator.features.account.SetupCodeParser
import com.example.authenticator.features.account.SetupCodeResult
import com.example.authenticator.features.scanner.QrImageDecoder
import com.example.authenticator.ui.components.AccountCardState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface HomeFilter {
    data object All : HomeFilter
    data object Favorites : HomeFilter
    data class InCategory(val id: UUID) : HomeFilter
}

data class HomeUiState(
    val loading: Boolean = true,
    val totalAccounts: Int = 0,
    val favorites: List<AccountCardState> = emptyList(),
    val accounts: List<AccountCardState> = emptyList(),
    val categories: List<Category> = emptyList(),
    val filter: HomeFilter = HomeFilter.All,
    val query: String = "",
    val sortOrder: AccountSortOrder = AccountSortOrder.CUSTOM,
    val lockAvailable: Boolean = false,
    val showGuide: Boolean = false,
)

sealed interface HomeEvent {
    data class Message(val text: String) : HomeEvent
    data object OpenConfirmation : HomeEvent
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    categoryRepository: CategoryRepository,
    private val settingsRepository: SettingsRepository,
    ticker: OtpTicker,
    private val generateCodes: GenerateOtpCodesUseCase,
    private val incrementHotp: IncrementHotpCounterUseCase,
    private val clipboard: SecureClipboard,
    private val imageDecoder: QrImageDecoder,
    private val pendingAccount: PendingAccountHolder,
    private val appLockManager: AppLockManager,
    vault: VaultManager,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow<HomeFilter>(HomeFilter.All)
    private val events = Channel<HomeEvent>(Channel.BUFFERED)
    val eventFlow: Flow<HomeEvent> = events.receiveAsFlow()

    /** Whether "Lock app" is offered (app lock enabled). */
    val lockAvailable: StateFlow<Boolean> = vault.authBound

    private data class Source(
        val accounts: List<Account>,
        val categories: List<Category>,
        val sortOrder: AccountSortOrder,
        val lockAvailable: Boolean,
        val showGuide: Boolean,
    )

    private val source: Flow<Source> = combine(
        accountRepository.observeAccounts(),
        categoryRepository.observeCategories(),
        settingsRepository.settings,
        vault.authBound,
    ) { accounts, categories, settings, lock ->
        Source(accounts, categories, settings.sortOrder, lock, settings.showTwoFaGuide)
    }

    private val view = combine(query, filter) { q, f -> q to f }

    /**
     * Collected with `collectAsStateWithLifecycle`: the shared ticker stops when the UI
     * is not visible, and `replayExpirationMillis = 0` discards stale codes so they are
     * recomputed immediately on resume.
     */
    val uiState: StateFlow<HomeUiState> = combine(source, view, ticker.ticks) { src, (q, f), now ->
        buildState(src, q, f, now)
    }
        .flowOn(cpu)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0),
            initialValue = HomeUiState(),
        )

    private fun buildState(src: Source, q: String, f: HomeFilter, now: Long): HomeUiState {
        val validFilter = if (f is HomeFilter.InCategory && src.categories.none { it.id == f.id }) HomeFilter.All else f
        val visible = src.accounts.filter { account ->
            AccountSorter.matches(account, q) && when (validFilter) {
                HomeFilter.All -> true
                HomeFilter.Favorites -> account.isFavorite
                is HomeFilter.InCategory -> account.categoryId == validFilter.id
            }
        }
        val sorted = AccountSorter.sort(visible, src.sortOrder)
        val codes = generateCodes(sorted, now)
        val cards = sorted.map { account ->
            val code = codes[account.id]
            AccountCardState(
                id = account.id,
                title = account.displayTitle,
                subtitle = account.displaySubtitle,
                color = account.color,
                icon = account.icon,
                type = account.type,
                digits = account.digits,
                isFavorite = account.isFavorite,
                code = code?.code,
                secondsRemaining = code?.secondsRemaining ?: 0,
                progress = code?.progress ?: 0f,
                isExpiring = code?.isExpiring ?: false,
                counter = account.counter,
                unavailable = code?.unavailable ?: false,
            )
        }
        // Favourites get their own section only in the unfiltered "All" view.
        val splitFavorites = validFilter == HomeFilter.All && q.isBlank()
        return HomeUiState(
            loading = false,
            totalAccounts = src.accounts.size,
            favorites = if (splitFavorites) cards.filter { it.isFavorite } else emptyList(),
            accounts = if (splitFavorites) cards.filterNot { it.isFavorite } else cards,
            categories = src.categories,
            filter = validFilter,
            query = q,
            sortOrder = src.sortOrder,
            lockAvailable = src.lockAvailable,
            showGuide = src.showGuide,
        )
    }

    fun onShowGuideChange(show: Boolean) {
        viewModelScope.launch { settingsRepository.setShowTwoFaGuide(show) }
    }

    fun onQueryChange(value: String) {
        query.value = value.take(100)
    }

    fun onFilterChange(value: HomeFilter) {
        filter.value = value
    }

    fun onSortOrderChange(order: AccountSortOrder) {
        viewModelScope.launch { settingsRepository.setSortOrder(order) }
    }

    fun onCopy(card: AccountCardState) {
        val code = card.code ?: return
        clipboard.copySensitive("One-time code", code)
        if (!clipboard.systemShowsConfirmation) {
            events.trySend(HomeEvent.Message("Code copied. It will be cleared from the clipboard in 30 seconds."))
        }
    }

    fun onToggleFavorite(card: AccountCardState) {
        viewModelScope.launch { accountRepository.setFavorite(card.id, !card.isFavorite) }
    }

    /** Explicit user action: the only place where an HOTP counter advances. */
    fun onNextHotpCode(card: AccountCardState) {
        viewModelScope.launch {
            if (incrementHotp(card.id) == null) {
                events.send(HomeEvent.Message("Could not update the counter."))
            }
        }
    }

    fun onLockNow() = appLockManager.lockNow()

    fun beginExternalFlow() = appLockManager.beginExternalFlow()

    fun onImagePicked(uri: Uri) {
        viewModelScope.launch {
            val payloads = imageDecoder.decode(uri)
            if (payloads.isEmpty()) {
                events.send(HomeEvent.Message("No QR code was found in that image."))
                return@launch
            }
            var firstError: String? = null
            for (payload in payloads) {
                when (val result = SetupCodeParser.parse(payload)) {
                    is SetupCodeResult.Accounts -> {
                        pendingAccount.setImport(result.import)
                        events.send(HomeEvent.OpenConfirmation)
                        return@launch
                    }
                    is SetupCodeResult.Error -> if (firstError == null) firstError = result.message
                }
            }
            events.send(HomeEvent.Message(firstError ?: "That QR code is not supported."))
        }
    }
}
