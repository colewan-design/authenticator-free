package com.example.authenticator.features.passwords

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.example.authenticator.core.crypto.PasswordGenerator
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.VaultState
import com.example.authenticator.core.utils.SecureClipboard
import com.example.authenticator.domain.model.VaultItemDraft
import com.example.authenticator.domain.model.VaultItemFields
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.domain.repository.VaultItemRepository
import com.example.authenticator.navigation.ItemEditorRoute
import com.example.authenticator.ui.components.BrandCatalog
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ItemEditorState(
    val type: VaultItemType = VaultItemType.LOGIN,
    val isNew: Boolean = true,
    val loaded: Boolean = false,
    val title: String = "",
    val serviceIcon: String = "",
    val fields: VaultItemFields = VaultItemFields(),
    val isFavorite: Boolean = false,
    val titleError: String? = null,
    val saving: Boolean = false,
    val finished: Boolean = false,
    val message: String? = null,
) {
    override fun toString(): String = "ItemEditorState(type=$type, title=$title, fields=<redacted>)"
}

@HiltViewModel
class ItemEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: VaultItemRepository,
    private val clipboard: SecureClipboard,
    vault: VaultManager,
) : ViewModel() {
    private val route = savedStateHandle.toRoute<ItemEditorRoute>()
    private val itemId: UUID? = route.itemId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    private val type = VaultItemType.entries.firstOrNull { it.name == route.type } ?: VaultItemType.LOGIN

    private val _state = MutableStateFlow(ItemEditorState(type = type, isNew = itemId == null))
    val state: StateFlow<ItemEditorState> = _state.asStateFlow()

    init {
        if (itemId == null) {
            val brand = route.service?.let(BrandCatalog::byKey)
            _state.value = ItemEditorState(
                type = type,
                isNew = true,
                loaded = true,
                title = brand?.let { "${it.title} Login" } ?: "",
                serviceIcon = brand?.let(BrandCatalog::iconValue) ?: "",
                fields = VaultItemFields(url = brand?.let { "https://${it.domain}" } ?: ""),
            )
        }
        viewModelScope.launch {
            vault.state.collect { state ->
                when {
                    state == VaultState.Unlocked && itemId != null && !_state.value.loaded -> load(itemId)
                    // Decrypted fields never outlive the unlocked session.
                    (state is VaultState.Locked && state.requiresAuthentication) || state is VaultState.Unavailable ->
                        if (itemId != null) _state.update { it.copy(fields = VaultItemFields(), loaded = false) }
                }
            }
        }
    }

    private suspend fun load(id: UUID) {
        val item = repository.getItem(id)
        if (item == null) {
            _state.update { it.copy(finished = true) }
            return
        }
        try {
            val fields = repository.decryptFields(item)
            _state.value = ItemEditorState(
                type = item.type,
                isNew = false,
                loaded = true,
                title = item.title,
                serviceIcon = item.serviceIcon,
                fields = fields,
                isFavorite = item.isFavorite,
            )
        } catch (e: VaultException) {
            _state.update { it.copy(message = "This item could not be decrypted.") }
        }
    }

    fun onTitleChange(value: String) = _state.update { it.copy(title = value.take(128), titleError = null) }

    fun onFieldsChange(transform: VaultItemFields.() -> VaultItemFields) = _state.update { it.copy(fields = it.fields.transform()) }

    fun toggleFavorite() = _state.update { it.copy(isFavorite = !it.isFavorite) }

    fun generatePassword() = onFieldsChange { copy(password = PasswordGenerator.generate()) }

    fun copy(label: String, value: String) {
        if (value.isEmpty()) return
        clipboard.copySensitive(label, value)
        if (!clipboard.systemShowsConfirmation) _state.update { it.copy(message = "$label copied. It will be cleared in 30 seconds.") }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun save() {
        val current = _state.value
        if (current.saving || !current.loaded) return
        val title = current.title.trim()
        if (title.isEmpty()) {
            _state.update { it.copy(titleError = "Enter a name.") }
            return
        }
        // Brand icon follows the name unless one was chosen from the service grid.
        val icon = current.serviceIcon.ifEmpty {
            if (current.type == VaultItemType.LOGIN) BrandCatalog.match(title)?.let(BrandCatalog::iconValue).orEmpty() else ""
        }
        val draft = VaultItemDraft(current.type, title, icon, current.fields, current.isFavorite)
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            try {
                if (itemId == null) repository.add(draft) else repository.update(itemId, draft)
                _state.update { it.copy(saving = false, finished = true, fields = VaultItemFields()) }
            } catch (e: VaultException) {
                _state.update { it.copy(saving = false, message = "The item could not be encrypted. Unlock the app and try again.") }
            }
        }
    }

    /** Moves the item to Recently Deleted. */
    fun delete() {
        val id = itemId ?: return
        viewModelScope.launch {
            repository.delete(id)
            _state.update { it.copy(finished = true, fields = VaultItemFields()) }
        }
    }

    override fun onCleared() {
        _state.update { it.copy(fields = VaultItemFields()) }
    }
}
