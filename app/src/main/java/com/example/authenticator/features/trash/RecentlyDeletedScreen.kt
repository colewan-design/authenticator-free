package com.example.authenticator.features.trash

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.utils.Clock
import com.example.authenticator.domain.model.TrashEntry
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.VaultItemRepository
import com.example.authenticator.domain.usecase.PurgeDeletedUseCase
import com.example.authenticator.features.passwords.ItemIcon
import com.example.authenticator.ui.components.CenteredBackBar
import com.example.authenticator.ui.components.ConfirmDialog
import com.example.authenticator.ui.components.ServiceAvatar
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class RecentlyDeletedViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val items: VaultItemRepository,
    private val clock: Clock,
) : ViewModel() {
    val entries: StateFlow<List<TrashEntry>> = combine(accounts.observeDeletedAccounts(), items.observeDeletedItems()) { a, i ->
        (a.map { TrashEntry.DeletedAccount(it) } + i.map { TrashEntry.DeletedItem(it) }).sortedByDescending { it.deletedAt }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun restore(entry: TrashEntry) = viewModelScope.launch {
        when (entry) {
            is TrashEntry.DeletedAccount -> accounts.restoreAccount(entry.id)
            is TrashEntry.DeletedItem -> items.restore(entry.id)
        }
    }

    fun deleteForever(entry: TrashEntry) = viewModelScope.launch {
        when (entry) {
            is TrashEntry.DeletedAccount -> accounts.deleteAccountForever(entry.id)
            is TrashEntry.DeletedItem -> items.deleteForever(entry.id)
        }
    }

    fun daysLeft(entry: TrashEntry): Long {
        val remaining = entry.deletedAt + PurgeDeletedUseCase.RETENTION_MILLIS - clock.nowMillis()
        return (remaining / (24L * 60 * 60 * 1000)).coerceAtLeast(0)
    }
}

@Composable
fun RecentlyDeletedScreen(onBack: () -> Unit, viewModel: RecentlyDeletedViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var forever by remember { mutableStateOf<TrashEntry?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = "Recently Deleted", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Deleted authenticators and items stay here for 30 days, then they are removed permanently.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (entries.isEmpty()) {
                item {
                    Text(
                        "Nothing here.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                }
            }
            items(entries, key = { it.id }) { entry ->
                val shape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                        .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (entry) {
                        is TrashEntry.DeletedAccount -> ServiceAvatar(entry.account.displayTitle, entry.account.color, entry.account.icon, size = 40.dp)
                        is TrashEntry.DeletedItem -> ItemIcon(entry.item, size = 40.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val kind = when (entry) {
                            is TrashEntry.DeletedAccount -> "Authenticator"
                            is TrashEntry.DeletedItem -> entry.item.type.singular
                        }
                        Text(
                            "$kind · ${viewModel.daysLeft(entry)} days left",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { viewModel.restore(entry) }) {
                        Icon(Icons.Outlined.Restore, contentDescription = "Restore ${entry.title}", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { forever = entry }) {
                        Icon(Icons.Outlined.DeleteForever, contentDescription = "Delete ${entry.title} forever", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    forever?.let { entry ->
        ConfirmDialog(
            title = "Delete forever?",
            message = "\"${entry.title}\" will be permanently erased from this device. This cannot be undone.",
            confirmLabel = "Delete forever",
            destructive = true,
            onConfirm = {
                forever = null
                viewModel.deleteForever(entry)
            },
            onDismiss = { forever = null },
        )
    }
}
