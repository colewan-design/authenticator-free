package com.example.authenticator.features.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.domain.model.AccountAppearance
import com.example.authenticator.ui.components.BackTopBar
import com.example.authenticator.ui.components.CategoryPicker
import com.example.authenticator.ui.components.DetailRow
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SectionTitle
import com.example.authenticator.ui.components.ServiceAvatar
import com.example.authenticator.ui.components.SoftCard
import com.example.authenticator.ui.components.SoftField

@Composable
fun ConfirmAccountScreen(
    onFinished: () -> Unit,
    viewModel: ConfirmAccountViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()

    LaunchedEffect(state.finished) {
        if (state.finished) onFinished()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackTopBar(title = if (state.isBatch) "Import accounts" else "Confirm account", onBack = viewModel::cancel) },
    ) { padding ->
        if (!state.available) {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    state.error ?: "There is no scanned account to confirm.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                PillButton(text = "Back", onClick = viewModel::cancel)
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
            if (state.isBatch) {
                BatchContent(state, viewModel)
            } else {
                SingleContent(state, viewModel)
            }

            if (categories.isNotEmpty()) {
                SectionTitle("Category")
                CategoryPicker(categories = categories, selected = state.categoryId, onSelect = viewModel::onCategoryChange)
            }

            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Spacer(Modifier.height(8.dp))
            PillButton(
                text = if (state.isBatch) "Add ${state.rows.count { it.selected }} accounts" else "Add account",
                onClick = viewModel::save,
                loading = state.saving,
                modifier = Modifier.fillMaxWidth(),
                testTag = "confirmAdd",
            )
            TextButton(onClick = viewModel::cancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SingleContent(state: ConfirmAccountState, viewModel: ConfirmAccountViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val title = state.issuer.ifBlank { state.accountName }
        ServiceAvatar(title = title, colorHex = AccountAppearance.defaultColorFor(title), icon = AccountAppearance.DEFAULT_ICON, size = 56.dp)
        Spacer(Modifier.width(16.dp))
        Text(
            "Check the details before saving. The secret key was read from the QR code and stays on this device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    state.duplicateOf?.let { DuplicateWarning("This looks like a duplicate of \"$it\". Saving will add a second entry.") }
    SoftField(label = "Issuer", value = state.issuer, onValueChange = viewModel::onIssuerChange)
    SoftField(label = "Account name", value = state.accountName, onValueChange = viewModel::onAccountNameChange, error = state.nameError)
    SoftCard {
        Text("Code settings", style = MaterialTheme.typography.titleSmall)
        DetailRow("Type", if (state.type == OtpType.TOTP) "Time-based (TOTP)" else "Counter-based (HOTP)")
        DetailRow("Algorithm", state.algorithm.uriName)
        DetailRow("Digits", state.digits.toString())
        if (state.type == OtpType.TOTP) DetailRow("Interval", "${state.period} seconds") else DetailRow("Starting counter", state.counter.toString())
    }
}

@Composable
private fun BatchContent(state: ConfirmAccountState, viewModel: ConfirmAccountViewModel) {
    Text(
        buildString {
            append("${state.rows.size} account${if (state.rows.size == 1) "" else "s"} found in this transfer code")
            state.batchLabel?.let { append(" ($it)") }
            append(". Choose which to add.")
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    if (state.skipped > 0) {
        DuplicateWarning("${state.skipped} account${if (state.skipped == 1) " uses" else "s use"} an unsupported format and will not be imported.")
    }
    state.rows.forEach { row ->
        val title = row.issuer.ifBlank { row.accountName }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable { viewModel.onRowToggle(row.index) }
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceAvatar(title = title, colorHex = AccountAppearance.defaultColorFor(title), icon = AccountAppearance.DEFAULT_ICON, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                val details = listOfNotNull(
                    row.accountName.takeIf { row.issuer.isNotBlank() && it.isNotBlank() },
                    if (row.type == OtpType.TOTP) "${row.digits} digits" else "Counter-based",
                    row.duplicateOf?.let { "already added" },
                ).joinToString(" · ")
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.duplicateOf != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Checkbox(checked = row.selected, onCheckedChange = { viewModel.onRowToggle(row.index) })
        }
    }
    if (state.batchLabel != null) {
        Text(
            "After adding, scan the next transfer code to import the remaining accounts.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DuplicateWarning(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(12.dp))
            Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
