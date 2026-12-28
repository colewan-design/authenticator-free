package com.example.authenticator.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.authenticator.domain.model.AccountAppearance
import com.example.authenticator.domain.model.Category
import com.example.authenticator.domain.repository.CategoryRepository
import com.example.authenticator.ui.components.BackTopBar
import com.example.authenticator.ui.components.ColorPicker
import com.example.authenticator.ui.components.ConfirmDialog
import com.example.authenticator.ui.components.parseColor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val repository: CategoryRepository,
) : ViewModel() {
    val categories: StateFlow<List<Category>> = repository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, color: String) = viewModelScope.launch { repository.addCategory(name, color) }
    fun update(category: Category) = viewModelScope.launch { repository.updateCategory(category) }
    fun delete(category: Category) = viewModelScope.launch { repository.deleteCategory(category.id) }

    fun move(from: Int, to: Int) {
        val list = categories.value.toMutableList()
        if (from !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(from))
        viewModelScope.launch { repository.reorder(list.map { it.id }) }
    }
}

private const val MAX_CATEGORY_NAME = 64

@Composable
fun CategoriesScreen(onBack: () -> Unit, viewModel: CategoriesViewModel = hiltViewModel()) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Category?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Category?>(null) }

    Scaffold(
        topBar = { BackTopBar(title = "Categories", onBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Outlined.Add, contentDescription = "Add category") }
        },
    ) { padding ->
        if (categories.isEmpty()) {
            Box(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Group accounts, for example into Work and Personal. Categories appear as filters on the home screen.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            itemsIndexed(categories, key = { _, c -> c.id }) { index, category ->
                ListItem(
                    headlineContent = { Text(category.name) },
                    leadingContent = {
                        Box(
                            Modifier
                                .size(20.dp)
                                .background(parseColor(category.color), CircleShape),
                        )
                    },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { viewModel.move(index, index - 1) }, enabled = index > 0) {
                                Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = "Move ${category.name} up")
                            }
                            IconButton(onClick = { viewModel.move(index, index + 1) }, enabled = index < categories.lastIndex) {
                                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = "Move ${category.name} down")
                            }
                            IconButton(onClick = { editing = category }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit ${category.name}")
                            }
                            IconButton(onClick = { deleting = category }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${category.name}")
                            }
                        }
                    },
                )
            }
        }
    }

    if (creating) {
        CategoryDialog(
            title = "New category",
            initialName = "",
            initialColor = AccountAppearance.COLORS[categories.size % AccountAppearance.COLORS.size],
            onConfirm = { name, color ->
                viewModel.add(name, color)
                creating = false
            },
            onDismiss = { creating = false },
        )
    }
    editing?.let { category ->
        CategoryDialog(
            title = "Edit category",
            initialName = category.name,
            initialColor = category.color,
            onConfirm = { name, color ->
                viewModel.update(category.copy(name = name, color = color))
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    deleting?.let { category ->
        ConfirmDialog(
            title = "Delete \"${category.name}\"?",
            message = "Accounts in this category are kept and become uncategorised.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                viewModel.delete(category)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun CategoryDialog(
    title: String,
    initialName: String,
    initialColor: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableStateOf(initialColor) }
    val trimmed = name.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_CATEGORY_NAME) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ColorPicker(selected = color, onSelect = { color = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed, color) }, enabled = trimmed.isNotEmpty()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
