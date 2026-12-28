package com.example.authenticator.features.passwords

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.ui.components.BrandBadge
import com.example.authenticator.ui.components.BrandCatalog
import com.example.authenticator.ui.components.CenteredBackBar
import com.example.authenticator.ui.components.ConfirmDialog
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SoftField

/** Reference "Save login details" form, adapted to each item type. */
@Composable
fun ItemEditorScreen(onBack: () -> Unit, viewModel: ItemEditorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    val title = if (state.isNew) "New ${state.type.singular.lowercase()}" else state.type.singular
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenteredBackBar(title = title, onBack = onBack) {
                IconButton(onClick = viewModel::toggleFavorite) {
                    Icon(
                        if (state.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (state.isFavorite) "Remove from favourites" else "Add to favourites",
                        tint = if (state.isFavorite) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!state.isNew) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (!state.loaded) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Unlock the app to view this item.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val brand = BrandCatalog.fromIconValue(state.serviceIcon)
            if (brand != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandBadge(brand, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(brand.title, style = MaterialTheme.typography.titleSmall)
                }
            }
            SoftField(
                label = if (state.type == VaultItemType.NOTE) "Title" else "Name",
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                placeholder = when (state.type) {
                    VaultItemType.LOGIN -> "Facebook Login"
                    VaultItemType.CARD -> "Personal Visa"
                    VaultItemType.NOTE -> "Wi-Fi password"
                    VaultItemType.IDENTITY -> "Passport"
                },
                error = state.titleError,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                testTag = "itemTitle",
            )
            when (state.type) {
                VaultItemType.LOGIN -> LoginFields(state, viewModel)
                VaultItemType.CARD -> CardFields(state, viewModel)
                VaultItemType.NOTE -> Unit
                VaultItemType.IDENTITY -> IdentityFields(state, viewModel)
            }
            SoftField(
                label = if (state.type == VaultItemType.NOTE) "Note" else "Notes",
                value = state.fields.notes,
                onValueChange = { v -> viewModel.onFieldsChange { copy(notes = v.take(10_000)) } },
                placeholder = "Type your Notes",
                singleLine = false,
                minLines = if (state.type == VaultItemType.NOTE) 8 else 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = false),
            )
            Spacer(Modifier.height(4.dp))
            PillButton(
                text = "Save",
                onClick = viewModel::save,
                loading = state.saving,
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .align(Alignment.CenterHorizontally),
                testTag = "saveItem",
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete \"${state.title}\"?",
            message = "It moves to Recently Deleted, where it stays for 30 days before it is removed permanently.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                viewModel.delete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun CopyButton(label: String, value: String, viewModel: ItemEditorViewModel) {
    if (value.isEmpty()) return
    IconButton(onClick = { viewModel.copy(label, value) }) {
        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy $label", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SecretField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    viewModel: ItemEditorViewModel,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Password,
    labelAction: (@Composable () -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    SoftField(
        label = label,
        value = value,
        onValueChange = onChange,
        placeholder = placeholder,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, autoCorrectEnabled = false),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        labelAction = labelAction,
        trailing = {
            Row {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (visible) "Hide $label" else "Show $label",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                CopyButton(label, value, viewModel)
            }
        },
    )
}

@Composable
private fun LoginFields(state: ItemEditorState, viewModel: ItemEditorViewModel) {
    SoftField(
        label = "User Name",
        value = state.fields.username,
        onValueChange = { v -> viewModel.onFieldsChange { copy(username = v.take(512)) } },
        placeholder = "@gmail.com",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
        trailing = { CopyButton("User name", state.fields.username, viewModel) },
    )
    SecretField(
        label = "Password",
        value = state.fields.password,
        onChange = { v -> viewModel.onFieldsChange { copy(password = v.take(1024)) } },
        viewModel = viewModel,
        placeholder = "Password",
        labelAction = {
            TextButton(onClick = viewModel::generatePassword) {
                Text("Generate Password", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        },
    )
    SoftField(
        label = "URL",
        value = state.fields.url,
        onValueChange = { v -> viewModel.onFieldsChange { copy(url = v.take(2048)) } },
        placeholder = "https://appleid.apple.com",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
    )
}

@Composable
private fun CardFields(state: ItemEditorState, viewModel: ItemEditorViewModel) {
    SoftField(
        label = "Cardholder name",
        value = state.fields.cardholder,
        onValueChange = { v -> viewModel.onFieldsChange { copy(cardholder = v.take(128)) } },
        placeholder = "Name on card",
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false),
    )
    SecretField(
        label = "Card number",
        value = state.fields.cardNumber,
        onChange = { v -> viewModel.onFieldsChange { copy(cardNumber = v.filter { it.isDigit() || it == ' ' }.take(23)) } },
        viewModel = viewModel,
        placeholder = "1234 5678 9012 3456",
        keyboardType = KeyboardType.NumberPassword,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SoftField(
            label = "Expiry",
            value = state.fields.expiry,
            onValueChange = { v -> viewModel.onFieldsChange { copy(expiry = v.filter { it.isDigit() || it == '/' }.take(7)) } },
            placeholder = "MM/YY",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.weight(1f)) {
            SecretField(
                label = "CVV",
                value = state.fields.cvv,
                onChange = { v -> viewModel.onFieldsChange { copy(cvv = v.filter(Char::isDigit).take(4)) } },
                viewModel = viewModel,
                placeholder = "•••",
                keyboardType = KeyboardType.NumberPassword,
            )
        }
    }
}

@Composable
private fun IdentityFields(state: ItemEditorState, viewModel: ItemEditorViewModel) {
    SoftField(
        label = "Full name",
        value = state.fields.fullName,
        onValueChange = { v -> viewModel.onFieldsChange { copy(fullName = v.take(256)) } },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
    )
    SoftField(
        label = "Email",
        value = state.fields.email,
        onValueChange = { v -> viewModel.onFieldsChange { copy(email = v.take(256)) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
    )
    SoftField(
        label = "Phone",
        value = state.fields.phone,
        onValueChange = { v -> viewModel.onFieldsChange { copy(phone = v.take(64)) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
    )
    SoftField(
        label = "Address",
        value = state.fields.address,
        onValueChange = { v -> viewModel.onFieldsChange { copy(address = v.take(512)) } },
        singleLine = false,
        minLines = 2,
    )
    SecretField(
        label = "ID number",
        value = state.fields.idNumber,
        onChange = { v -> viewModel.onFieldsChange { copy(idNumber = v.take(128)) } },
        viewModel = viewModel,
        placeholder = "Passport or ID number",
        keyboardType = KeyboardType.Text,
    )
}
