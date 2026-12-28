package com.example.authenticator.features.backup

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.authenticator.core.security.AuthOutcome
import com.example.authenticator.core.security.BackupCrypto
import com.example.authenticator.domain.model.BackupSelection
import com.example.authenticator.domain.model.DuplicatePolicy
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.features.passwords.ItemTypeStyle
import com.example.authenticator.ui.components.CenteredBackBar
import com.example.authenticator.ui.components.OrangePillButton
import com.example.authenticator.ui.components.PasswordField
import com.example.authenticator.ui.components.PillButton
import com.example.authenticator.ui.components.SegmentedChoice
import com.example.authenticator.ui.components.SoftCard
import com.example.authenticator.ui.components.rememberSecurityPrompt
import java.time.LocalDate

/** Reference "Backup" screen: master Sync & Backup switch, what to include, backup and CSV buttons. */
@Composable
fun BackupScreen(onBack: () -> Unit, onOpenYourData: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prompt = rememberSecurityPrompt()
    val snackbar = remember { SnackbarHostState() }

    var passwordFor by remember { mutableStateOf<PasswordPurpose?>(null) }
    var pendingPassword by remember { mutableStateOf("") }
    var csvWarning by remember { mutableStateOf(false) }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.enableAutoBackup(uri, pendingPassword)
        }
        pendingPassword = ""
    }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupCrypto.MIME_TYPE)) { uri ->
        if (uri != null) viewModel.export(uri, pendingPassword)
        pendingPassword = ""
    }
    val createCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportCsv(uri)
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    fun withAuth(title: String, action: () -> Unit) {
        if (prompt.isDeviceSecure) {
            prompt.authenticate(title, "Confirm it's you") { if (it == AuthOutcome.Success) action() }
        } else {
            action()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = "Backup", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val toggleAuto: (Boolean) -> Unit = { enable ->
                if (enable) withAuth("Turn on Sync & Backup") { passwordFor = PasswordPurpose.AUTO } else viewModel.disableAutoBackup()
            }
            SoftCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // The whole row toggles (larger touch target, works with TalkBack).
                    modifier = Modifier.clickable(enabled = !state.working) { toggleAuto(!state.autoBackupEnabled) },
                ) {
                    IconBubble(Icons.Outlined.CloudSync, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Sync & Backup your All Data", style = MaterialTheme.typography.titleSmall)
                        Text(
                            state.autoBackupError ?: state.autoBackupStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.autoBackupError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.autoBackupEnabled, enabled = !state.working, onCheckedChange = null)
                }
                if (state.autoBackupEnabled) {
                    TextButton(onClick = viewModel::backupNow, enabled = !state.working) { Text("Back up now") }
                }
            }

            SoftCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp)) {
                Text(
                    "Select data to include",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                SelectionRow(Icons.Outlined.VerifiedUser, MaterialTheme.colorScheme.primary, "Authenticator codes", state.accountCount, state.selection.authenticators) {
                    viewModel.setSelection(state.selection.copy(authenticators = it))
                }
                VaultItemType.entries.forEach { type ->
                    SelectionRow(ItemTypeStyle.icon(type), ItemTypeStyle.color(type), type.label, state.itemCounts[type] ?: 0, state.selection.includes(type)) { on ->
                        viewModel.setSelection(state.selection.with(type, on))
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            OrangePillButton(
                text = "Backup to Drive or Files",
                onClick = { withAuth("Export backup") { passwordFor = PasswordPurpose.EXPORT } },
                enabled = state.selectedCount > 0 && !state.working,
                loading = state.working,
                modifier = Modifier.fillMaxWidth(),
            )
            PillButton(
                text = "Export CSV",
                onClick = { csvWarning = true },
                enabled = (state.itemCounts[VaultItemType.LOGIN] ?: 0) > 0 && !state.working,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Backups are encrypted with your password (AES-256-GCM). Choose Google Drive or any folder in the system picker. " +
                    "CSV contains your logins in plain text.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinkRow(Icons.Outlined.FolderOpen, "Your Data", "${state.files.size} file${if (state.files.size == 1) "" else "s"} created by the app", onOpenYourData)
            Spacer(Modifier.height(24.dp))
        }
    }

    passwordFor?.let { purpose ->
        PasswordDialog(
            title = if (purpose == PasswordPurpose.AUTO) "Set backup password" else "Backup password",
            message = if (purpose == PasswordPurpose.AUTO) {
                "Automatic backups are encrypted with this password. You need it to restore. Next, choose the folder to back up to."
            } else {
                "The backup file is encrypted with this password. Without it, the file cannot be opened."
            },
            validate = viewModel::validatePassword,
            onConfirm = { password ->
                passwordFor = null
                pendingPassword = password
                viewModel.beginExternalFlow()
                if (purpose == PasswordPurpose.AUTO) {
                    pickFolder.launch(null)
                } else {
                    createBackup.launch("authenticator-backup-${LocalDate.now()}.${BackupCrypto.FILE_EXTENSION}")
                }
            },
            onDismiss = { passwordFor = null },
        )
    }

    if (csvWarning) {
        AlertDialog(
            onDismissRequest = { csvWarning = false },
            title = { Text("Export unencrypted CSV?") },
            text = {
                Text(
                    "The CSV file contains your logins and passwords in plain text. Anyone who can read the file can read " +
                        "your passwords. Use it only to move to another password manager, then delete it.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    csvWarning = false
                    withAuth("Export passwords") {
                        viewModel.beginExternalFlow()
                        createCsv.launch("PASSWORDS.csv")
                    }
                }) { Text("Export", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { csvWarning = false }) { Text("Cancel") } },
        )
    }
}

private enum class PasswordPurpose { AUTO, EXPORT }

private fun BackupSelection.with(type: VaultItemType, on: Boolean) = when (type) {
    VaultItemType.LOGIN -> copy(logins = on)
    VaultItemType.CARD -> copy(cards = on)
    VaultItemType.NOTE -> copy(notes = on)
    VaultItemType.IDENTITY -> copy(identities = on)
}

@Composable
private fun IconBubble(icon: ImageVector, tint: Color) {
    Box(
        Modifier
            .size(36.dp)
            .background(tint, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SelectionRow(icon: ImageVector, tint: Color, label: String, count: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text("(%02d)".format(count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    message: String,
    validate: (String, String) -> String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.imePadding()) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                PasswordField(value = password, onValueChange = { password = it; error = null }, label = "Password")
                PasswordField(
                    value = confirm,
                    onValueChange = { confirm = it; error = null },
                    label = "Confirm password",
                    error = error,
                    imeAction = ImeAction.Done,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val problem = validate(password, confirm)
                if (problem != null) error = problem else onConfirm(password)
            }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Import & Export: restore a backup, or export one. */
@Composable
fun ImportExportScreen(onBack: () -> Unit, onOpenBackup: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.onImportFileChosen(uri)
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = "Import & Export", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SoftCard {
                Text("Restore from backup", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val preview = state.preview
                when {
                    preview != null -> RestorePreview(
                        preview = preview,
                        policy = state.policy,
                        restoring = state.restoring,
                        error = state.importError,
                        onPolicyChange = viewModel::onPolicyChange,
                        onRestore = viewModel::restore,
                        onCancel = viewModel::cancelImport,
                    )
                    state.importUri == null -> {
                        Text(
                            "Choose a backup file. You'll see what it contains before anything is restored.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = "Choose backup file",
                            onClick = {
                                viewModel.beginExternalFlow()
                                openDocument.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        Text("File selected. Enter its password to decrypt it.", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        PasswordField(
                            value = state.importPassword,
                            onValueChange = viewModel::onImportPasswordChange,
                            label = "Backup password",
                            error = state.importError,
                            imeAction = ImeAction.Done,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = viewModel::cancelImport, modifier = Modifier.weight(1f)) { Text("Cancel") }
                            PillButton(text = "Decrypt", onClick = viewModel::decrypt, loading = state.decrypting, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            SoftCard {
                Text("Export", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Create an encrypted backup file or a CSV of your logins on the Backup screen.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                PillButton(text = "Open Backup", onClick = onOpenBackup, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun RestorePreview(
    preview: PreviewUi,
    policy: DuplicatePolicy,
    restoring: Boolean,
    error: String?,
    onPolicyChange: (DuplicatePolicy) -> Unit,
    onRestore: () -> Unit,
    onCancel: () -> Unit,
) {
    Text(
        "Backup from ${preview.exportedAt}: ${preview.items.size} item${if (preview.items.size == 1) "" else "s"}, " +
            "${preview.categoryCount} categor${if (preview.categoryCount == 1) "y" else "ies"}.",
        style = MaterialTheme.typography.bodyMedium,
    )
    if (preview.invalidCount > 0) {
        Text(
            "${preview.invalidCount} invalid entr${if (preview.invalidCount == 1) "y" else "ies"} will be skipped.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Column(Modifier.padding(vertical = 8.dp)) {
        preview.items.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        listOf(item.kind, item.subtitle).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (item.duplicate) AssistChip(onClick = {}, label = { Text("Duplicate") })
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
    if (preview.duplicateCount > 0) {
        Text("${preview.duplicateCount} already exist. What should happen to them?", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(
            options = DuplicatePolicy.entries,
            selected = policy,
            label = { if (it == DuplicatePolicy.SKIP) "Keep existing" else "Replace" },
            onSelect = onPolicyChange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
        PillButton(text = "Restore", onClick = onRestore, loading = restoring, modifier = Modifier.weight(1f))
    }
}

/** Reference "Your Data": files the app created, with a delete action. */
@Composable
fun YourDataScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CenteredBackBar(title = "Your Data", onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(16.dp),
        ) {
            if (state.files.isEmpty()) {
                Text(
                    "No backup or export files created by this app were found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                state.files.forEach { file ->
                    val isCsv = file.name.endsWith(".csv", ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBubble(if (isCsv) Icons.Outlined.Description else Icons.Outlined.Lock, if (isCsv) Color(0xFF22A06B) else MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name.uppercase(), style = MaterialTheme.typography.titleSmall)
                            Text(
                                (file.sizeBytes?.let { formatSize(it) } ?: "") + if (isCsv) " · not encrypted" else " · encrypted",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCsv) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            PillButton(
                text = "Delete your Backup Data",
                onClick = { confirm = true },
                enabled = state.files.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete backup files?") },
            text = { Text("The ${state.files.size} file(s) listed here will be deleted from where they were saved. Your accounts in the app are not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    viewModel.deleteAllFiles()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f kB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
