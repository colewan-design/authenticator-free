package com.example.authenticator.features.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.R
import com.example.authenticator.domain.model.AccountSortOrder
import com.example.authenticator.ui.components.AccountCard
import com.example.authenticator.ui.components.AccountCardState
import com.example.authenticator.ui.components.ActionSheetDialog
import com.example.authenticator.ui.components.InfoToggleCard
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SectionTitle
import com.example.authenticator.ui.components.SoftCard
import com.example.authenticator.ui.components.WelcomeHeader
import com.example.authenticator.ui.components.parseColor
import java.util.UUID

/** The 2FA tab: welcome header, 2FA Guide card and the "Authentications" list. */
@Composable
fun HomeScreen(
    onMenu: () -> Unit,
    onScan: () -> Unit,
    onScanGoogle: () -> Unit,
    onManualEntry: () -> Unit,
    onOpenAccount: (UUID) -> Unit,
    onOpenConfirmation: () -> Unit,
    onOpenGuide: () -> Unit,
    onReorder: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showAddSheet by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.onImagePicked(uri)
    }

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is HomeEvent.Message -> snackbarHostState.showSnackbar(event.text)
                HomeEvent.OpenConfirmation -> onOpenConfirmation()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddSheet = true },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(6.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Add account")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                WelcomeHeader(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    onMenu = onMenu,
                    actions = {
                        if (state.lockAvailable) {
                            IconButton(onClick = viewModel::onLockNow) {
                                Icon(Icons.Outlined.Lock, contentDescription = "Lock now", tint = Color.White)
                            }
                        }
                    },
                )
            }
            item(key = "guide") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    InfoToggleCard(
                        icon = Icons.Outlined.Info,
                        title = "2FA Guide",
                        subtitle = "Detailed 2FA Guides for you",
                        checked = state.showGuide,
                        onCheckedChange = viewModel::onShowGuideChange,
                        onClick = onOpenGuide,
                    )
                    AnimatedVisibility(visible = state.showGuide) {
                        GuideSteps(onReadMore = onOpenGuide)
                    }
                }
            }
            if (state.categories.isNotEmpty() && state.totalAccounts > 0) {
                item(key = "filters") { FilterRow(state = state, onFilterChange = viewModel::onFilterChange) }
            }
            item(key = "title") {
                AuthenticationsTitle(
                    sortOrder = state.sortOrder,
                    onSortOrderChange = viewModel::onSortOrderChange,
                    onReorder = onReorder,
                )
            }
            when {
                state.loading -> Unit
                state.totalAccounts == 0 -> item(key = "empty") { EmptyState(onAdd = { showAddSheet = true }) }
                state.favorites.isEmpty() && state.accounts.isEmpty() -> item(key = "no-results") {
                    Text(
                        "No accounts match.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 32.dp),
                    )
                }
                else -> {
                    if (state.favorites.isNotEmpty()) {
                        item(key = "fav-header") { SectionTitle("Favourites", Modifier.padding(horizontal = 16.dp)) }
                        items(state.favorites, key = { "fav-${it.id}" }) { card -> AccountItem(card, viewModel, onOpenAccount) }
                        if (state.accounts.isNotEmpty()) {
                            item(key = "all-header") { SectionTitle("All accounts", Modifier.padding(horizontal = 16.dp)) }
                        }
                    }
                    items(state.accounts, key = { it.id }) { card -> AccountItem(card, viewModel, onOpenAccount) }
                }
            }
        }
    }

    if (showAddSheet) {
        ActionSheetDialog(
            options = listOf(
                "Scan QR Code" to {
                    showAddSheet = false
                    onScan()
                },
                "Upload Photo" to {
                    showAddSheet = false
                    viewModel.beginExternalFlow()
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                "Enter Manually" to {
                    showAddSheet = false
                    onManualEntry()
                },
                "Google Authenticator" to {
                    showAddSheet = false
                    onScanGoogle()
                },
            ),
            onDismiss = { showAddSheet = false },
        )
    }
}

@Composable
private fun AccountItem(card: AccountCardState, viewModel: HomeViewModel, onOpenAccount: (UUID) -> Unit) {
    AccountCard(
        state = card,
        onCopy = { viewModel.onCopy(card) },
        onOpen = { onOpenAccount(card.id) },
        onNextCode = { viewModel.onNextHotpCode(card) },
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun AuthenticationsTitle(
    sortOrder: AccountSortOrder,
    onSortOrderChange: (AccountSortOrder) -> Unit,
    onReorder: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp),
    ) {
        SectionTitle("Authentications", Modifier.weight(1f))
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort accounts", tint = MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                AccountSortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = { Text(order.label) },
                        onClick = {
                            menu = false
                            onSortOrderChange(order)
                        },
                        trailingIcon = { if (order == sortOrder) Icon(Icons.Outlined.Check, contentDescription = "Selected") },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Edit custom order…") },
                    onClick = {
                        menu = false
                        onReorder()
                    },
                )
            }
        }
    }
}

@Composable
private fun GuideSteps(onReadMore: () -> Unit) {
    SoftCard(modifier = Modifier.padding(top = 8.dp)) {
        listOf(
            "1. On the service's website, open security settings and turn on two-factor authentication.",
            "2. Tap + here and scan the QR code it shows (or enter the setup key).",
            "3. Type the 6-digit code from this app into the website to confirm.",
            "4. Save the service's recovery codes somewhere safe.",
        ).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
        }
        TextButton(onClick = onReadMore) { Text("Read the full guide") }
    }
}

@Composable
private fun FilterRow(state: HomeUiState, onFilterChange: (HomeFilter) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        item {
            FilterChip(selected = state.filter == HomeFilter.All, onClick = { onFilterChange(HomeFilter.All) }, label = { Text("All") })
        }
        item {
            FilterChip(
                selected = state.filter == HomeFilter.Favorites,
                onClick = { onFilterChange(HomeFilter.Favorites) },
                label = { Text("Favourites") },
            )
        }
        items(state.categories, key = { it.id }) { category ->
            val selected = state.filter == HomeFilter.InCategory(category.id)
            FilterChip(
                selected = selected,
                onClick = { onFilterChange(if (selected) HomeFilter.All else HomeFilter.InCategory(category.id)) },
                label = { Text(category.name) },
                leadingIcon = {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(parseColor(category.color), CircleShape),
                    )
                },
            )
        }
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.onboard_secure),
            contentDescription = null,
            modifier = Modifier.size(width = 220.dp, height = 180.dp),
        )
        Text("No authenticators yet", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            "Scan the QR code from a service's two-factor settings, or enter its setup key.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        PillButton(text = "Add account", onClick = onAdd)
    }
}
