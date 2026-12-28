package com.example.authenticator.features.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.AuthOutcome
import com.example.authenticator.ui.components.BackTopBar
import com.example.authenticator.ui.components.CategoryPicker
import com.example.authenticator.ui.components.ColorPicker
import com.example.authenticator.ui.components.ConfirmDialog
import com.example.authenticator.ui.components.DetailRow
import com.example.authenticator.ui.components.IconPicker
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SecureWindowEffect
import com.example.authenticator.ui.components.SoftField
import com.example.authenticator.ui.components.SectionHeader
import com.example.authenticator.ui.components.ServiceAvatar
import com.example.authenticator.ui.components.rememberSecurityPrompt
import com.example.authenticator.ui.theme.SecretKeyStyle

@Composable
fun EditAccountScreen(
    onBack: () -> Unit,
    viewModel: EditAccountViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val prompt = rememberSecurityPrompt()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }
    var noScreenLock by remember { mutableStateOf(false) }

    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackTopBar(title = "Edit account", onBack = onBack) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete account", tint = MaterialTheme.colorScheme.error)
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        if (state.missing) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This account no longer exists.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ServiceAvatar(
                    title = state.issuer.ifBlank { state.accountName },
                    colorHex = state.color,
                    icon = state.icon,
                    size = 64.dp,
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.issuer.ifBlank { state.accountName }, style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (state.type == OtpType.TOTP) "Time-based · ${state.digits} digits" else "Counter-based · ${state.digits} digits",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SoftField(
                label = "Name",
                value = state.issuer,
                onValueChange = { value -> viewModel.edit { copy(issuer = value) } },
                placeholder = "Service name",
            )
            SoftField(
                label = "User Name",
                value = state.accountName,
                onValueChange = { value -> viewModel.edit { copy(accountName = value) } },
                placeholder = "you@example.com",
                error = state.nameError,
            )

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Favourite", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = state.isFavorite, onCheckedChange = { checked -> viewModel.edit { copy(isFavorite = checked) } })
            }

            SectionHeader("Category")
            CategoryPicker(categories = categories, selected = state.categoryId, onSelect = { id -> viewModel.edit { copy(categoryId = id) } })

            SectionHeader("Colour")
            ColorPicker(selected = state.color, onSelect = { hex -> viewModel.edit { copy(color = hex) } })

            SectionHeader("Icon")
            IconPicker(selected = state.icon, colorHex = state.color, onSelect = { key -> viewModel.edit { copy(icon = key) } })

            SectionHeader("Code settings")
            DetailRow("Algorithm", state.algorithm.uriName)
            DetailRow("Digits", state.digits.toString())
            if (state.type == OtpType.TOTP) {
                DetailRow("Interval", "${state.period} seconds")
            } else {
                SoftField(
                    label = "Counter",
                    value = state.counterText,
                    onValueChange = { value -> viewModel.edit { copy(counterText = value.filter(Char::isDigit).take(19)) } },
                    error = state.counterError,
                    supporting = "Only change this to resynchronise with the service.",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }

            SectionHeader("Secret key")
            val revealed = state.revealed
            if (revealed == null) {
                Text(
                    "Show the setup key and QR code to move this account to another authenticator. You'll need to confirm it's you.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        if (!prompt.isDeviceSecure) {
                            noScreenLock = true
                        } else {
                            prompt.authenticate("Show secret key", "Confirm it's you to reveal the setup key") { outcome ->
                                if (outcome == AuthOutcome.Success) viewModel.revealAfterAuthentication()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Key, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Show key and QR code")
                }
            } else {
                RevealedSecretCard(revealed = revealed, onHide = viewModel::hide)
            }

            Spacer(Modifier.height(8.dp))
            PillButton(
                text = "Save",
                onClick = viewModel::save,
                enabled = state.dirty,
                loading = state.saving,
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this account?",
            message = "\"${state.issuer.ifBlank { state.accountName }}\" moves to Recently Deleted for 30 days. " +
                "Make sure two-factor authentication is turned off for it, or that you have another way to sign in.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                viewModel.delete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (noScreenLock) {
        ConfirmDialog(
            title = "Screen lock required",
            message = "Set a PIN, pattern or password for this device to reveal secret keys.",
            confirmLabel = "OK",
            onConfirm = { noScreenLock = false },
            onDismiss = { noScreenLock = false },
        )
    }
}

@Composable
private fun RevealedSecretCard(revealed: RevealedSecretUi, onHide: () -> Unit) {
    // Screenshots are blocked while the secret is visible, whatever the setting.
    SecureWindowEffect()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                bitmap = revealed.qr,
                contentDescription = "QR code containing the secret key",
                modifier = Modifier
                    .widthIn(max = 260.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(Color.White),
            )
            Text(revealed.base32, style = SecretKeyStyle)
            Text(
                "Anyone with this key can generate your codes. It hides automatically in one minute.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onHide) {
                Icon(Icons.Outlined.VisibilityOff, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Hide")
            }
        }
    }
}
