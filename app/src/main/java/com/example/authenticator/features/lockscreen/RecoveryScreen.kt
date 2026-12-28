package com.example.authenticator.features.lockscreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.authenticator.core.security.VaultUnavailableReason

/**
 * Shown when the encryption key is unavailable. Data is never erased automatically:
 * the user decides whether to retry or to erase and restore from a backup.
 */
@Composable
fun RecoveryScreen(
    reason: VaultUnavailableReason,
    resetting: Boolean,
    onRetry: () -> Unit,
    onErase: () -> Unit,
) {
    var confirmErase by remember { mutableStateOf(false) }
    val (title, body) = when (reason) {
        VaultUnavailableReason.KEY_INVALIDATED -> "Encryption key disabled by Android" to
            "Android permanently disabled the key that protects your accounts, usually because the device's screen lock " +
            "was removed or reset. The encrypted accounts are still stored, but they can no longer be decrypted on this device."
        VaultUnavailableReason.KEY_MISSING -> "Encryption key not found" to
            "The key that protects your accounts is missing from this device's secure storage. This can happen after " +
            "restoring app data from another device or after a system update problem."
        VaultUnavailableReason.CORRUPTED -> "Encrypted data is damaged" to
            "The stored encryption key failed its integrity check, so it cannot be used safely."
        VaultUnavailableReason.KEYSTORE_ERROR -> "Secure storage unavailable" to
            "Android's secure key storage reported an error. This is often temporary — try again, or restart the device."
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.height(56.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Nothing has been deleted. If you have an encrypted backup, you can erase this data and restore the backup. " +
                    "Otherwise you will need each service's recovery codes to sign in again.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
            OutlinedButton(onClick = onRetry, enabled = !resetting, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { confirmErase = true },
                enabled = !resetting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Erase and start over") }
        }
    }

    if (confirmErase) {
        var understood by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            title = { Text("Erase inaccessible data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "The encrypted accounts on this device will be deleted. You can restore an encrypted backup " +
                            "afterwards from Settings → Backup & restore.",
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.selectable(selected = understood, role = Role.Checkbox, onClick = { understood = !understood }),
                    ) {
                        Checkbox(checked = understood, onCheckedChange = null)
                        Text("I understand this cannot be undone", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmErase = false
                        onErase()
                    },
                    enabled = understood,
                ) { Text("Erase") }
            },
            dismissButton = { TextButton(onClick = { confirmErase = false }) { Text("Cancel") } },
        )
    }
}
