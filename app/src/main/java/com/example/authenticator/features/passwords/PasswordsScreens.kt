package com.example.authenticator.features.passwords

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.R
import com.example.authenticator.domain.model.VaultItem
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.ui.components.Brand
import com.example.authenticator.ui.components.BrandBadge
import com.example.authenticator.ui.components.BrandCatalog
import com.example.authenticator.ui.components.CenteredBackBar
import com.example.authenticator.ui.components.InfoToggleCard
import com.example.authenticator.ui.components.SearchPill
import com.example.authenticator.ui.components.SectionTitle
import com.example.authenticator.ui.components.WelcomeHeader

/** Passwords tab from the reference: header, Category / Favorite tiles, Sync & Backup card, list. */
@Composable
fun PasswordsTab(
    onMenu: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onAddLogin: () -> Unit,
    onAddItem: (VaultItemType) -> Unit,
    viewModel: PasswordsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var chooseType by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { chooseType = true },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(6.dp),
                modifier = Modifier.offset(y = 36.dp),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Add item")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 72.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "header") {
                WelcomeHeader(query = state.query, onQueryChange = viewModel::onQueryChange, onMenu = onMenu)
            }
            item(key = "tiles") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ShortcutTile(Icons.Outlined.GridView, MaterialTheme.colorScheme.primary, "Category", onOpenCategories, Modifier.weight(1f))
                    ShortcutTile(Icons.Outlined.Favorite, Color(0xFFFF4D6D), "Favorite", onOpenFavorites, Modifier.weight(1f))
                }
            }
            item(key = "sync") {
                InfoToggleCard(
                    icon = Icons.Outlined.CloudSync,
                    title = if (state.syncEnabled) "Sync & Backup is ON" else "Sync & Back are OFF",
                    subtitle = state.syncStatus,
                    checked = state.syncEnabled,
                    onCheckedChange = { onOpenBackup() },
                    onClick = onOpenBackup,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item(key = "title") { SectionTitle("Passwords", Modifier.padding(horizontal = 16.dp)) }
            when {
                state.loading -> Unit
                state.totalItems == 0 -> item(key = "empty") {
                    EmptyItems(
                        title = "Nothing saved yet",
                        message = "Tap + to save a login, credit card, note or identity. Everything is encrypted on this device.",
                    )
                }
                state.items.isEmpty() -> item(key = "none") {
                    Text(
                        "No items match.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                    )
                }
                else -> items(state.items, key = { it.id }) { item ->
                    VaultItemRow(
                        item = item,
                        onClick = { onOpenItem(item) },
                        onToggleFavorite = { viewModel.toggleFavorite(item) },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }

    if (chooseType) {
        ItemTypeDialog(
            onSelect = { type ->
                chooseType = false
                if (type == VaultItemType.LOGIN) onAddLogin() else onAddItem(type)
            },
            onDismiss = { chooseType = false },
        )
    }
}

@Composable
private fun ShortcutTile(icon: ImageVector, tint: Color, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun EmptyItems(title: String, message: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.Image(
            painterResource(R.drawable.onboard_passwords),
            contentDescription = null,
            modifier = Modifier.size(width = 200.dp, height = 166.dp),
        )
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Reference "Category" screen: item types with counts. */
@Composable
fun ItemCategoriesScreen(onBack: () -> Unit, onOpenType: (VaultItemType) -> Unit, viewModel: PasswordsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CenteredBackBar(title = "Category", onBack = onBack)
        Column(Modifier.padding(horizontal = 8.dp)) {
            VaultItemType.entries.forEach { type ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenType(type) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(ItemTypeStyle.icon(type), contentDescription = null, tint = ItemTypeStyle.color(type))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(type.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "(%02d)".format(state.counts[type] ?: 0),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        Modifier
                            .size(22.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Items of one type, or favourites. */
@Composable
fun ItemListScreen(
    onBack: () -> Unit,
    onOpenItem: (VaultItem) -> Unit,
    onAdd: (VaultItemType?) -> Unit,
    viewModel: ItemListViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = state.title, onBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onAdd(viewModel.itemType) },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
            ) { Icon(Icons.Outlined.Add, contentDescription = "Add item") }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SearchPill(
                    query = state.query,
                    onQueryChange = viewModel::onQueryChange,
                    placeholder = "Search...",
                    background = MaterialTheme.colorScheme.surfaceContainer,
                )
            }
            if (state.items.isEmpty()) {
                item { EmptyItems(title = "No items", message = "Items you save here appear in this list.") }
            }
            items(state.items, key = { it.id }) { item ->
                VaultItemRow(item = item, onClick = { onOpenItem(item) }, onToggleFavorite = { viewModel.toggleFavorite(item) })
            }
        }
    }
}

/** Reference "Choose a login service" grid. */
@Composable
fun ServicePickerScreen(onBack: () -> Unit, onPick: (Brand?) -> Unit) {
    var query by remember { mutableStateOf("") }
    val brands = remember(query) {
        val all = BrandCatalog.featuredLoginServices + (BrandCatalog.brands - BrandCatalog.featuredLoginServices.toSet())
        all.filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CenteredBackBar(title = "Category", onBack = onBack)
        SearchPill(
            query = query,
            onQueryChange = { query = it.take(50) },
            placeholder = "Search...",
            background = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "new") {
                ServiceTile(label = "New Log in", highlighted = true, onClick = { onPick(null) }) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(Color.White, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            items(brands, key = { it.key }) { brand ->
                ServiceTile(label = "${brand.title}\nLog in", highlighted = false, onClick = { onPick(brand) }) {
                    BrandBadge(brand, size = 40.dp)
                }
            }
        }
    }
}

@Composable
private fun ServiceTile(label: String, highlighted: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .aspectRatio(0.95f)
            .clip(shape)
            .background(if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, if (highlighted) Color.Transparent else MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon()
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) Color.White else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}
