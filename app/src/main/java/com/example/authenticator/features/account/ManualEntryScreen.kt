package com.example.authenticator.features.account

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.domain.model.Category
import com.example.authenticator.ui.components.BackTopBar
import com.example.authenticator.ui.components.CategoryPicker
import com.example.authenticator.ui.components.ConfirmDialog
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SectionTitle
import com.example.authenticator.ui.components.SegmentedChoice
import com.example.authenticator.ui.components.SoftField

@Composable
fun ManualEntryScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: ManualEntryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            BackTopBar(title = "Enter Manually", onBack = onBack) {
                // Always reachable, even when the keyboard covers the bottom of the form.
                IconButton(onClick = viewModel::save, enabled = !state.saving) {
                    Icon(Icons.Outlined.Check, contentDescription = "Save account", tint = MaterialTheme.colorScheme.primary)
                }
            }
        },
    ) { padding ->
        ManualEntryForm(
            state = state,
            categories = categories,
            onChange = viewModel::update,
            onSave = viewModel::save,
            modifier = Modifier.padding(padding),
        )
    }

    state.duplicateOf?.let { existing ->
        ConfirmDialog(
            title = "Possible duplicate",
            message = "An account for \"$existing\" already exists with the same name or key. Add this one anyway?",
            confirmLabel = "Add anyway",
            onConfirm = viewModel::confirmDuplicate,
            onDismiss = viewModel::dismissDuplicate,
        )
    }
}

/** Stateless form, also used by UI tests. */
@Composable
fun ManualEntryForm(
    state: ManualEntryState,
    categories: List<Category>,
    onChange: (ManualEntryState.() -> ManualEntryState) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var secretVisible by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoftField(
            label = "Issuer",
            value = state.issuer,
            onValueChange = { value -> onChange { copy(issuer = value) } },
            placeholder = "e.g. GitHub",
            error = state.errors.issuer,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            testTag = "issuer",
        )
        SoftField(
            label = "Account name",
            value = state.accountName,
            onValueChange = { value -> onChange { copy(accountName = value) } },
            placeholder = "you@example.com",
            error = state.errors.accountName,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            testTag = "accountName",
        )
        SoftField(
            label = "Secret key",
            value = state.secret,
            onValueChange = { value -> onChange { copy(secret = value.take(512)) } },
            placeholder = "Setup key from the service",
            error = state.errors.secret,
            supporting = "Letters A–Z and digits 2–7. Spaces are ignored.",
            visualTransformation = if (secretVisible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSave() }),
            trailing = {
                IconButton(onClick = { secretVisible = !secretVisible }) {
                    Icon(
                        if (secretVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (secretVisible) "Hide key" else "Show key",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            testTag = "secret",
        )

        Text("OTP type", style = MaterialTheme.typography.labelLarge)
        SegmentedChoice(
            options = OtpType.entries,
            selected = state.type,
            label = { if (it == OtpType.TOTP) "Time-based" else "Counter-based" },
            onSelect = { type -> onChange { copy(type = type) } },
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.type == OtpType.TOTP) {
            SoftField(
                label = "Time interval (seconds)",
                value = state.period,
                onValueChange = { value -> onChange { copy(period = value.filter(Char::isDigit).take(4)) } },
                error = state.errors.period,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                testTag = "period",
            )
        } else {
            SoftField(
                label = "Starting counter",
                value = state.counter,
                onValueChange = { value -> onChange { copy(counter = value.filter(Char::isDigit).take(19)) } },
                error = state.errors.counter,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                testTag = "counter",
            )
        }

        TextButton(onClick = { advanced = !advanced }) {
            Text(if (advanced) "Hide advanced options" else "Algorithm and digits")
            Icon(if (advanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(visible = advanced) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Algorithm", style = MaterialTheme.typography.labelLarge)
                SegmentedChoice(
                    options = OtpAlgorithm.entries,
                    selected = state.algorithm,
                    label = { it.uriName },
                    onSelect = { algorithm -> onChange { copy(algorithm = algorithm) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Number of digits", style = MaterialTheme.typography.labelLarge)
                SegmentedChoice(
                    options = listOf(6, 8),
                    selected = state.digits,
                    label = { "$it digits" },
                    onSelect = { digits -> onChange { copy(digits = digits) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Most services use SHA1, 6 digits and 30 seconds. Only change these if the service says so.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (categories.isNotEmpty()) {
            SectionTitle("Category")
            CategoryPicker(categories = categories, selected = state.categoryId, onSelect = { id -> onChange { copy(categoryId = id) } })
        }

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(4.dp))
        PillButton(
            text = "Save",
            onClick = onSave,
            loading = state.saving,
            modifier = Modifier
                .fillMaxWidth(0.6f)
                .align(Alignment.CenterHorizontally),
            testTag = "save",
        )
        Spacer(Modifier.height(24.dp))
    }
}
