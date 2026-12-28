package com.example.authenticator.features.passwords

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.authenticator.domain.model.VaultItem
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.repository.VaultItemRepository
import com.example.authenticator.navigation.ItemListRoute
import com.example.authenticator.navigation.ItemListRouteFilters
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PasswordsUiState(
    val loading: Boolean = true,
    val items: List<VaultItem> = emptyList(),
    val totalItems: Int = 0,
    val counts: Map<VaultItemType, Int> = emptyMap(),
    val favorites: Int = 0,
    val query: String = "",
    val syncEnabled: Boolean = false,
    val syncStatus: String = "",
)

/** Passwords tab: searchable list, category and favourite shortcuts, Sync & Backup status. */
@HiltViewModel
class PasswordsViewModel @Inject constructor(
    private val repository: VaultItemRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val query = MutableStateFlow("")

    val state: StateFlow<PasswordsUiState> = combine(
        repository.observeItems(),
        query,
        settingsRepository.settings,
    ) { items, q, settings ->
        val filtered = items.filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) }
        PasswordsUiState(
            loading = false,
            items = filtered,
            totalItems = items.size,
            counts = VaultItemType.entries.associateWith { type -> items.count { it.type == type } },
            favorites = items.count { it.isFavorite },
            query = q,
            syncEnabled = settings.autoBackupEnabled,
            syncStatus = when {
                !settings.autoBackupEnabled -> "Tap to back up your data automatically"
                settings.lastAutoBackupError != null -> settings.lastAutoBackupError
                settings.lastBackupAt > 0 -> "Last backup " +
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(settings.lastBackupAt))
                else -> "Waiting for the first backup"
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PasswordsUiState())

    fun onQueryChange(value: String) {
        query.value = value.take(100)
    }

    fun toggleFavorite(item: VaultItem) {
        viewModelScope.launch { repository.setFavorite(item.id, !item.isFavorite) }
    }
}

data class ItemListUiState(val title: String = "", val items: List<VaultItem> = emptyList(), val query: String = "")

/** Items of one type, or favourites. */
@HiltViewModel
class ItemListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: VaultItemRepository,
) : ViewModel() {
    private val filter = savedStateHandle.toRoute<ItemListRoute>().filter
    private val type = VaultItemType.entries.firstOrNull { it.name == filter }
    private val query = MutableStateFlow("")

    val state: StateFlow<ItemListUiState> = combine(repository.observeItems(), query) { items, q ->
        val matching = items
            .filter { if (filter == ItemListRouteFilters.FAVORITES) it.isFavorite else it.type == type }
            .filter { q.isBlank() || it.title.contains(q.trim(), ignoreCase = true) }
        ItemListUiState(title = type?.label ?: "Favorite", items = matching, query = q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ItemListUiState(title = type?.label ?: "Favorite"))

    val itemType: VaultItemType? get() = type

    fun onQueryChange(value: String) {
        query.value = value.take(100)
    }

    fun toggleFavorite(item: VaultItem) {
        viewModelScope.launch { repository.setFavorite(item.id, !item.isFavorite) }
    }
}
