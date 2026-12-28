package com.example.authenticator.features.account

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.authenticator.domain.model.Account
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.usecase.AccountSorter
import com.example.authenticator.ui.components.BackTopBar
import com.example.authenticator.ui.components.ServiceAvatar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReorderState(val accounts: List<Account> = emptyList(), val saved: Boolean = false)

/** Accessible reordering with explicit move buttons (works with TalkBack and switch access). */
@HiltViewModel
class ReorderViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ReorderState())
    val state: StateFlow<ReorderState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = ReorderState(AccountSorter.sort(accountRepository.getAccounts(), AccountSortOrder.CUSTOM))
        }
    }

    fun move(from: Int, to: Int) {
        val list = _state.value.accounts.toMutableList()
        if (from !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(from))
        _state.value = _state.value.copy(accounts = list)
    }

    fun save() {
        viewModelScope.launch {
            accountRepository.reorder(_state.value.accounts.map { it.id })
            settingsRepository.setSortOrder(AccountSortOrder.CUSTOM)
            _state.value = _state.value.copy(saved = true)
        }
    }
}

@Composable
fun ReorderScreen(onBack: () -> Unit, viewModel: ReorderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    Scaffold(
        topBar = {
            BackTopBar(title = "Custom order", onBack = onBack) {
                IconButton(onClick = viewModel::save) { Icon(Icons.Outlined.Check, contentDescription = "Save order") }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            itemsIndexed(state.accounts, key = { _, account -> account.id }) { index, account ->
                ListItem(
                    headlineContent = { Text(account.displayTitle) },
                    supportingContent = { if (account.displaySubtitle.isNotBlank()) Text(account.displaySubtitle) },
                    leadingContent = {
                        ServiceAvatar(title = account.displayTitle, colorHex = account.color, icon = account.icon, size = 40.dp)
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { viewModel.move(index, index - 1) }, enabled = index > 0) {
                                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move ${account.displayTitle} up")
                            }
                            Spacer(Modifier.width(4.dp))
                            IconButton(onClick = { viewModel.move(index, index + 1) }, enabled = index < state.accounts.lastIndex) {
                                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Move ${account.displayTitle} down")
                            }
                        }
                    },
                )
            }
        }
    }
}
