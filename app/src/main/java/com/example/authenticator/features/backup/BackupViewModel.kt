package com.example.authenticator.features.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.core.security.AppLockManager
import com.example.authenticator.core.security.BackupCrypto
import com.example.authenticator.core.security.BackupException
import com.example.authenticator.core.security.VaultException
import com.example.authenticator.core.security.VaultManager
import com.example.authenticator.core.security.VaultState
import com.example.authenticator.data.backup.AutoBackupManager
import com.example.authenticator.domain.model.BackupPreview
import com.example.authenticator.domain.model.BackupSelection
import com.example.authenticator.domain.model.DuplicatePolicy
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.domain.repository.AccountRepository
import com.example.authenticator.domain.repository.BackupRepository
import com.example.authenticator.domain.repository.SettingsRepository
import com.example.authenticator.domain.repository.StoredFileInfo
import com.example.authenticator.domain.repository.VaultItemRepository
import com.example.authenticator.domain.usecase.ExportBackupUseCase
import com.example.authenticator.domain.usecase.ExportLoginsCsvUseCase
import com.example.authenticator.domain.usecase.PreviewBackupUseCase
import com.example.authenticator.domain.usecase.RestoreBackupUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PreviewItemUi(val title: String, val subtitle: String, val kind: String, val duplicate: Boolean)

data class PreviewUi(
    val items: List<PreviewItemUi>,
    val newCount: Int,
    val duplicateCount: Int,
    val invalidCount: Int,
    val categoryCount: Int,
    val exportedAt: String,
)

data class BackupState(
    val accountCount: Int = 0,
    val itemCounts: Map<VaultItemType, Int> = emptyMap(),
    val selection: BackupSelection = BackupSelection(),
    val autoBackupEnabled: Boolean = false,
    val autoBackupStatus: String = "",
    val autoBackupError: String? = null,
    val working: Boolean = false,
    val importUri: String? = null,
    val importPassword: String = "",
    val importError: String? = null,
    val decrypting: Boolean = false,
    val preview: PreviewUi? = null,
    val policy: DuplicatePolicy = DuplicatePolicy.SKIP,
    val restoring: Boolean = false,
    val files: List<StoredFileInfo> = emptyList(),
    val message: String? = null,
) {
    override fun toString(): String = "BackupState(accounts=$accountCount, working=$working)"

    val selectedCount: Int
        get() = (if (selection.authenticators) accountCount else 0) +
            VaultItemType.entries.filter { selection.includes(it) }.sumOf { itemCounts[it] ?: 0 }
}

@HiltViewModel
class BackupViewModel @Inject constructor(
    accountRepository: AccountRepository,
    vaultItemRepository: VaultItemRepository,
    private val settingsRepository: SettingsRepository,
    private val backupRepository: BackupRepository,
    private val exportBackup: ExportBackupUseCase,
    private val exportCsv: ExportLoginsCsvUseCase,
    private val previewBackup: PreviewBackupUseCase,
    private val restoreBackup: RestoreBackupUseCase,
    private val autoBackupManager: AutoBackupManager,
    private val appLockManager: AppLockManager,
    vault: VaultManager,
) : ViewModel() {

    private val _state = MutableStateFlow(BackupState())
    val state: StateFlow<BackupState> = _state.asStateFlow()

    /** Decrypted backup awaiting confirmation. Wiped on restore, cancel, lock or when the screen closes. */
    private var preview: BackupPreview? = null

    init {
        viewModelScope.launch {
            combine(
                accountRepository.observeAccounts(),
                vaultItemRepository.observeItems(),
                settingsRepository.settings,
            ) { accounts, items, settings -> Triple(accounts.size, items, settings) }
                .collect { (accounts, items, settings) ->
                    _state.update {
                        it.copy(
                            accountCount = accounts,
                            itemCounts = VaultItemType.entries.associateWith { type -> items.count { item -> item.type == type } },
                            selection = settings.backupSelection,
                            autoBackupEnabled = settings.autoBackupEnabled,
                            autoBackupError = settings.lastAutoBackupError,
                            autoBackupStatus = when {
                                !settings.autoBackupEnabled -> "Off"
                                settings.lastBackupAt > 0 -> "Last backup " +
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(settings.lastBackupAt))
                                else -> "On"
                            },
                        )
                    }
                    refreshFiles(settings.writtenFiles)
                }
        }
        viewModelScope.launch {
            vault.state.collect { state ->
                if ((state is VaultState.Locked && state.requiresAuthentication) || state is VaultState.Unavailable) {
                    clearPreview()
                    _state.update { it.copy(preview = null, importPassword = "") }
                }
            }
        }
    }

    private suspend fun refreshFiles(uris: Set<String>) {
        val files = uris.mapNotNull { uri ->
            backupRepository.fileInfo(uri) ?: run {
                settingsRepository.removeWrittenFile(uri)
                null
            }
        }.sortedBy { it.name }
        _state.update { it.copy(files = files) }
    }

    fun beginExternalFlow() = appLockManager.beginExternalFlow()
    fun consumeMessage() = _state.update { it.copy(message = null) }
    fun onImportPasswordChange(value: String) = _state.update { it.copy(importPassword = value, importError = null) }
    fun onPolicyChange(policy: DuplicatePolicy) = _state.update { it.copy(policy = policy) }

    fun setSelection(selection: BackupSelection) {
        viewModelScope.launch { settingsRepository.setBackupSelection(selection) }
    }

    fun validatePassword(password: String, confirm: String): String? = when {
        password.length < BackupCrypto.MIN_PASSWORD_LENGTH ->
            "Use at least ${BackupCrypto.MIN_PASSWORD_LENGTH} characters (12 or more recommended)."
        password != confirm -> "The passwords do not match."
        else -> null
    }

    /** Turns on "Sync & Backup" with a folder the user picked (permission already persisted). */
    fun enableAutoBackup(folderUri: Uri, password: String) {
        val chars = password.toCharArray()
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            try {
                backupRepository.setAutoBackupPassword(chars)
                settingsRepository.setAutoBackup(true, folderUri.toString())
                val error = autoBackupManager.backupNow()
                _state.update { it.copy(working = false, message = error ?: "Sync & Backup is on. Your data is backed up automatically.") }
            } catch (e: VaultException) {
                _state.update { it.copy(working = false, message = "Unlock the app and try again.") }
            } catch (e: IOException) {
                _state.update { it.copy(working = false, message = "The key could not be saved.") }
            } finally {
                chars.fill('\u0000')
            }
        }
    }

    fun disableAutoBackup() {
        viewModelScope.launch {
            backupRepository.clearAutoBackupKey()
            settingsRepository.setAutoBackup(false, null)
            _state.update { it.copy(message = "Sync & Backup is off. Existing backup files are kept.") }
        }
    }

    fun backupNow() {
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            val error = autoBackupManager.backupNow()
            _state.update { it.copy(working = false, message = error ?: "Backup saved.") }
        }
    }

    fun export(uri: Uri, password: String) {
        val chars = password.toCharArray()
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            try {
                val count = exportBackup(uri.toString(), chars, _state.value.selection)
                settingsRepository.addWrittenFile(uri.toString())
                _state.update {
                    it.copy(working = false, message = "Backup saved with $count item${if (count == 1) "" else "s"}. Keep the file and its password safe.")
                }
            } catch (e: VaultException) {
                _state.update { it.copy(working = false, message = "Unlock the app and try again.") }
            } catch (e: IOException) {
                _state.update { it.copy(working = false, message = "The file could not be written.") }
            } catch (e: SecurityException) {
                _state.update { it.copy(working = false, message = "Permission to write the file was denied.") }
            } finally {
                chars.fill('\u0000')
            }
        }
    }

    fun exportCsv(uri: Uri) {
        _state.update { it.copy(working = true) }
        viewModelScope.launch {
            try {
                val count = exportCsv(uri.toString())
                settingsRepository.addWrittenFile(uri.toString())
                _state.update {
                    it.copy(working = false, message = "Exported $count login${if (count == 1) "" else "s"} to CSV. The file is NOT encrypted — delete it after use.")
                }
            } catch (e: VaultException) {
                _state.update { it.copy(working = false, message = "Unlock the app and try again.") }
            } catch (e: IOException) {
                _state.update { it.copy(working = false, message = "The file could not be written.") }
            } catch (e: SecurityException) {
                _state.update { it.copy(working = false, message = "Permission to write the file was denied.") }
            }
        }
    }

    fun deleteAllFiles() {
        viewModelScope.launch {
            var failed = 0
            for (file in _state.value.files) {
                if (backupRepository.deleteFile(file.uri)) settingsRepository.removeWrittenFile(file.uri) else failed++
            }
            _state.update {
                it.copy(message = if (failed == 0) "Backup data deleted." else "$failed file(s) could not be deleted.")
            }
        }
    }

    fun onImportFileChosen(uri: Uri) {
        clearPreview()
        _state.update { it.copy(importUri = uri.toString(), importError = null, preview = null) }
    }

    fun decrypt() {
        val s = _state.value
        val uri = s.importUri ?: return
        if (s.decrypting) return
        if (s.importPassword.isEmpty()) {
            _state.update { it.copy(importError = "Enter the backup password.") }
            return
        }
        val password = s.importPassword.toCharArray()
        _state.update { it.copy(decrypting = true, importError = null) }
        viewModelScope.launch {
            try {
                val result = previewBackup(uri, password)
                preview = result
                _state.update { it.copy(decrypting = false, importPassword = "", preview = result.toUi()) }
            } catch (e: BackupException) {
                _state.update { it.copy(decrypting = false, importError = messageFor(e.reason)) }
            } catch (e: VaultException) {
                _state.update { it.copy(decrypting = false, importError = "Unlock the app and try again.") }
            } catch (e: IOException) {
                _state.update { it.copy(decrypting = false, importError = "The file could not be read.") }
            } catch (e: SecurityException) {
                _state.update { it.copy(decrypting = false, importError = "Permission to read the file was denied.") }
            } finally {
                password.fill('\u0000')
            }
        }
    }

    fun restore() {
        val pending = preview ?: return
        if (_state.value.restoring) return
        _state.update { it.copy(restoring = true) }
        viewModelScope.launch {
            try {
                val result = restoreBackup(pending, _state.value.policy)
                preview = null
                val parts = buildList {
                    add("${result.added} added")
                    if (result.replaced > 0) add("${result.replaced} replaced")
                    if (result.skipped > 0) add("${result.skipped} skipped")
                }
                _state.update {
                    it.copy(restoring = false, preview = null, importUri = null, message = "Restore complete: ${parts.joinToString(", ")}.")
                }
            } catch (e: VaultException) {
                _state.update { it.copy(restoring = false, importError = "Unlock the app and try again.") }
            }
        }
    }

    fun cancelImport() {
        clearPreview()
        _state.update { it.copy(preview = null, importUri = null, importPassword = "", importError = null) }
    }

    private fun clearPreview() {
        preview?.contents?.wipe()
        preview = null
    }

    override fun onCleared() {
        clearPreview()
    }

    private fun BackupPreview.toUi(): PreviewUi {
        val accountRows = items.map {
            PreviewItemUi(
                title = it.entry.displayTitle,
                subtitle = if (it.entry.issuer.isBlank()) "" else it.entry.accountName,
                kind = if (it.entry.type == OtpType.TOTP) "2FA" else "2FA (counter)",
                duplicate = it.duplicateOf != null,
            )
        }
        val itemRows = contents.items.map {
            PreviewItemUi(title = it.title, subtitle = "", kind = it.type.singular, duplicate = it.id in duplicateVaultItems)
        }
        return PreviewUi(
            items = accountRows + itemRows,
            newCount = newCount,
            duplicateCount = duplicateCount,
            invalidCount = contents.invalidEntries,
            categoryCount = contents.categories.size,
            exportedAt = if (contents.exportedAt > 0) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(contents.exportedAt))
            } else {
                "unknown date"
            },
        )
    }

    private fun messageFor(reason: BackupException.Reason): String = when (reason) {
        BackupException.Reason.TOO_LARGE -> "The file is too large to be a backup."
        BackupException.Reason.INVALID_FORMAT -> "This is not an Authenticator backup file."
        BackupException.Reason.UNSUPPORTED_VERSION -> "This backup was made by a newer version of the app."
        BackupException.Reason.INVALID_PARAMETERS -> "The backup header is invalid or damaged."
        BackupException.Reason.AUTHENTICATION_FAILED -> "Incorrect password, or the file is damaged."
        BackupException.Reason.INVALID_CONTENT -> "The backup contents are damaged."
    }
}
