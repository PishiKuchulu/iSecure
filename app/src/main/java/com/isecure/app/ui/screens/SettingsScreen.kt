package com.isecure.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowCircleUp
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isecure.app.core.drive.DriveBackupFile
import com.isecure.app.core.i18n.SUPPORTED_LOCALES
import com.isecure.app.core.model.AppTheme
import com.isecure.app.core.model.UserSettings
import com.isecure.app.state.ChangePasswordResult
import com.isecure.app.state.UpdateUiState
import com.isecure.app.state.VaultState
import com.isecure.app.ui.components.AccordionCard
import com.isecure.app.ui.components.AppShieldLogo
import com.isecure.app.ui.components.ConfirmActionDialog
import com.isecure.app.ui.components.PasswordTextField
import com.isecure.app.ui.components.StatusBanner
import com.isecure.app.ui.theme.BrandBlue
import com.isecure.app.ui.theme.BrandViolet
import com.isecure.app.ui.theme.DangerRose
import com.isecure.app.ui.theme.InfoTeal
import com.isecure.app.ui.theme.SecureEmerald
import com.isecure.app.ui.theme.WarnAmber
import kotlinx.coroutines.launch

private sealed interface DrivePendingAction {
    data class Overwrite(val file: DriveBackupFile) : DrivePendingAction
    data class Delete(val file: DriveBackupFile) : DrivePendingAction
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(state: VaultState) {
    val strings = state.strings
    val settings = state.settings
    val scope = rememberCoroutineScope()

    var openTheme by remember { mutableStateOf(true) }
    var openLang by remember { mutableStateOf(false) }
    var openSecurity by remember { mutableStateOf(true) }
    var openDisplay by remember { mutableStateOf(false) }
    var openDrive by remember { mutableStateOf(false) }
    var openLocal by remember { mutableStateOf(false) }
    var openUpdates by remember { mutableStateOf(false) }
    var openAbout by remember { mutableStateOf(false) }

    // Biometric dialogs
    var showBioConfirm by remember { mutableStateOf(false) }
    var bioError by remember { mutableStateOf<String?>(null) }

    // Change Master Password dialog
    var showChangeMaster by remember { mutableStateOf(false) }
    var changeMasterNotice by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // Local & Drive backup status/dialogs
    var localStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var driveStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var pendingDriveAction by remember { mutableStateOf<DrivePendingAction?>(null) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var restoreError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Theme
        item {
            AccordionCard(
                icon = Icons.Outlined.Palette,
                iconTint = BrandBlue,
                title = strings.theme,
                expanded = openTheme,
                onToggle = { openTheme = !openTheme },
            ) {
                val options = listOf(
                    AppTheme.LIGHT to strings.themeLight,
                    AppTheme.DARK to strings.themeDark,
                    AppTheme.AMOLED to strings.themeAmoled,
                    AppTheme.SYSTEM to strings.themeSystem,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { (theme, label) ->
                        FilterChip(
                            selected = settings.theme == theme,
                            onClick = { state.updateSettings(settings.copy(theme = theme)) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        // 2. Language
        item {
            AccordionCard(
                icon = Icons.Outlined.Language,
                iconTint = InfoTeal,
                title = strings.languageTitle,
                expanded = openLang,
                onToggle = { openLang = !openLang },
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SUPPORTED_LOCALES.forEach { loc ->
                        FilterChip(
                            selected = settings.language == loc.code,
                            onClick = { state.updateSettings(settings.copy(language = loc.code)) },
                            label = { Text(loc.displayName) },
                        )
                    }
                }
            }
        }

        // 3. Security & Timeouts + Biometric + Change Master Password
        item {
            AccordionCard(
                icon = Icons.Outlined.Shield,
                iconTint = BrandViolet,
                title = strings.securityAndTimeouts,
                expanded = openSecurity,
                onToggle = { openSecurity = !openSecurity },
            ) {
                Text(strings.autoLock, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserSettings.VALID_AUTO_LOCK.forEach { minutes ->
                        FilterChip(
                            selected = settings.autoLockMinutes == minutes,
                            onClick = { state.updateSettings(settings.copy(autoLockMinutes = minutes)) },
                            label = {
                                Text(if (minutes == 0) strings.autoLockDisabled else "${minutes}m")
                            },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Text(strings.clipboardAuto, style = MaterialTheme.typography.titleSmall)
                Text(
                    strings.clipboardAutoDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UserSettings.VALID_CLIPBOARD_CLEAR.forEach { sec ->
                        FilterChip(
                            selected = settings.clipboardClearSeconds == sec,
                            onClick = { state.updateSettings(settings.copy(clipboardClearSeconds = sec)) },
                            label = { Text(if (sec == 0) strings.clipDisabled else "${sec}s") },
                        )
                    }
                }

                if (state.biometricAvailable) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = BrandViolet)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(strings.biometricSetting, style = MaterialTheme.typography.titleSmall)
                            Text(
                                strings.biometricSettingDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.biometricEnabled,
                            onCheckedChange = { checked ->
                                if (checked) {
                                    bioError = null
                                    showBioConfirm = true
                                } else {
                                    state.disableBiometric()
                                }
                            },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                OutlinedButton(
                    onClick = {
                        changeMasterNotice = null
                        showChangeMaster = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Password, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.changeMasterPassword)
                }
                changeMasterNotice?.let { (ok, msg) ->
                    StatusBanner(text = msg, color = if (ok) SecureEmerald else DangerRose)
                }
            }
        }

        // 4. Display & Privacy (FLAG_SECURE)
        item {
            AccordionCard(
                icon = Icons.Outlined.Lock,
                iconTint = SecureEmerald,
                title = strings.displayAndPrivacy,
                expanded = openDisplay,
                onToggle = { openDisplay = !openDisplay },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(strings.screenshotProtect, style = MaterialTheme.typography.titleSmall)
                        Text(
                            strings.screenshotProtectDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = settings.screenshotProtection,
                        onCheckedChange = { enabled ->
                            state.updateSettings(settings.copy(screenshotProtection = enabled))
                        },
                    )
                }
            }
        }

        // 5. Google Drive Backup
        item {
            AccordionCard(
                icon = Icons.Outlined.Cloud,
                iconTint = BrandBlue,
                title = strings.driveBackupTitle,
                expanded = openDrive,
                onToggle = { openDrive = !openDrive },
            ) {
                Text(
                    strings.driveBackupDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!state.driveSignedIn) {
                    Button(
                        onClick = {
                            scope.launch {
                                driveStatus = null
                                val ok = state.signInToDrive()
                                if (ok) driveStatus = true to strings.driveConnectedMsg
                            }
                        },
                        enabled = !state.driveBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.driveBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(strings.connectGoogleDrive)
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SecureEmerald.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    state.driveUser?.displayName ?: strings.driveConnectedMsg,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = SecureEmerald,
                                )
                                state.driveUser?.email?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            IconButton(
                                onClick = { scope.launch { state.signOutFromDrive(); driveStatus = null } },
                                enabled = !state.driveBusy,
                            ) {
                                Icon(Icons.Outlined.Logout, contentDescription = strings.signOut)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    driveStatus = null
                                    val ok = state.backupToDrive()
                                    if (ok) driveStatus = true to strings.driveSavedMsg
                                }
                            },
                            enabled = !state.driveBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.Cloud, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.backupToDrive)
                        }
                        OutlinedButton(
                            onClick = { scope.launch { state.refreshDriveBackups() } },
                            enabled = !state.driveBusy,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = strings.refresh, modifier = Modifier.size(18.dp))
                        }
                    }

                    if (state.driveBackups.isEmpty()) {
                        Text(
                            strings.noDriveBackups,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.driveBackups.forEach { file ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        file.name,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sizeKb = file.size?.toLongOrNull()?.let { " · ${maxOf(1L, it / 1024L)} KB" }.orEmpty()
                                    Text(
                                        "${file.modifiedTime?.take(19).orEmpty()}$sizeKb",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            onClick = {
                                                scope.launch {
                                                    val raw = state.downloadDriveBackup(file)
                                                    if (raw != null) {
                                                        restoreError = null
                                                        pendingRestoreJson = raw
                                                    }
                                                }
                                            },
                                            enabled = !state.driveBusy,
                                        ) {
                                            Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.restore)
                                        }
                                        TextButton(
                                            onClick = { pendingDriveAction = DrivePendingAction.Overwrite(file) },
                                            enabled = !state.driveBusy,
                                        ) {
                                            Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(strings.overwrite)
                                        }
                                        Spacer(Modifier.weight(1f))
                                        IconButton(
                                            onClick = { pendingDriveAction = DrivePendingAction.Delete(file) },
                                            enabled = !state.driveBusy,
                                        ) {
                                            Icon(Icons.Outlined.Delete, contentDescription = strings.deleteEntry, tint = DangerRose)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                state.driveError?.let {
                    StatusBanner(
                        text = it,
                        color = DangerRose,
                        actionLabel = strings.dismiss,
                        onAction = { state.clearDriveError() },
                    )
                }
                driveStatus?.let { (ok, msg) ->
                    StatusBanner(text = msg, color = if (ok) SecureEmerald else DangerRose)
                }
            }
        }

        // 6. Local Encrypted File Backup (SAF)
        item {
            AccordionCard(
                icon = Icons.Outlined.Download,
                iconTint = Color(0xFFF97316),
                title = strings.cloudBackupTitle,
                expanded = openLocal,
                onToggle = { openLocal = !openLocal },
            ) {
                Text(
                    strings.cloudBackupDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            scope.launch {
                                localStatus = null
                                val saved = state.exportBackupToFile()
                                if (saved) localStatus = true to strings.exportSuccessMsg
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.exportFile)
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                localStatus = null
                                val raw = state.pickBackupFile()
                                if (raw != null) {
                                    restoreError = null
                                    pendingRestoreJson = raw
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.restore)
                    }
                }
                localStatus?.let { (ok, msg) ->
                    StatusBanner(text = msg, color = if (ok) SecureEmerald else DangerRose)
                }
            }
        }

        // 7. App Updates
        item {
            AccordionCard(
                icon = Icons.Outlined.ArrowCircleUp,
                iconTint = SecureEmerald,
                title = strings.updatesTitle,
                expanded = openUpdates,
                onToggle = { openUpdates = !openUpdates },
            ) {
                Text(
                    strings.updatesDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(strings.currentVersionLabel, style = MaterialTheme.typography.labelSmall)
                        Text(
                            "v${state.appVersion}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                when (val u = state.updateState) {
                    UpdateUiState.Idle -> Unit
                    UpdateUiState.Checking -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    UpdateUiState.UpToDate -> StatusBanner(text = strings.upToDateMsg, color = SecureEmerald)
                    is UpdateUiState.Available -> {
                        val mb = "%.2f MB".format(u.info.sizeBytes / (1024.0 * 1024.0))
                        Text(
                            "${strings.updateAvailableMsg} v${u.info.version} ($mb)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        )
                        Button(
                            onClick = { scope.launch { state.downloadUpdate(u.info) } },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(strings.downloadUpdate)
                        }
                    }
                    is UpdateUiState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { u.percent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            if (u.percent < 100) "${strings.downloadingMsg} ${u.percent}%" else strings.verifyingMsg,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    is UpdateUiState.Ready -> {
                        StatusBanner(text = "SHA-256 ✓ • Signer ✓", color = SecureEmerald)
                        Button(
                            onClick = { state.installUpdate(u.info, u.path) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(strings.installUpdate)
                        }
                    }
                    is UpdateUiState.NeedsPermission -> {
                        StatusBanner(text = strings.installPermissionMsg, color = WarnAmber)
                        Button(
                            onClick = { state.installUpdate(u.info, u.path) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(strings.installUpdate)
                        }
                    }
                    is UpdateUiState.Error -> {
                        StatusBanner(text = "${strings.updateFailedMsg} ${u.message}", color = DangerRose)
                    }
                }

                OutlinedButton(
                    onClick = { scope.launch { state.checkForUpdate(silent = false) } },
                    enabled = state.updateState !is UpdateUiState.Checking && state.updateState !is UpdateUiState.Downloading,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (state.updateState is UpdateUiState.Checking) strings.checkingUpdates else strings.checkForUpdates,
                    )
                }
            }
        }

        // 8. About
        item {
            AccordionCard(
                icon = Icons.Outlined.Info,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                title = strings.aboutTitle,
                expanded = openAbout,
                onToggle = { openAbout = !openAbout },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppShieldLogo(size = 54.dp, cornerRadius = 15.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("iSecure v${state.appVersion}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Native Kotlin • Jetpack Compose",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        strings.aboutDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            "PBKDF2-HMAC-SHA256 (600k) + AES-256-GCM",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }

    // Enable Biometric confirmation modal
    if (showBioConfirm) {
        var candidate by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBioConfirm = false },
            title = { Text(strings.biometricSetting) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.biometricConfirmPassword, style = MaterialTheme.typography.bodySmall)
                    PasswordTextField(
                        value = candidate,
                        onValueChange = { candidate = it; bioError = null },
                        label = strings.masterPassword,
                        showContentDescription = strings.show,
                        hideContentDescription = strings.hide,
                        isError = bioError != null,
                    )
                    bioError?.let {
                        Text(it, color = DangerRose, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val err = state.enableBiometric(candidate)
                            if (err == null) {
                                showBioConfirm = false
                                candidate = ""
                            } else {
                                bioError = err
                            }
                        }
                    },
                    enabled = candidate.isNotEmpty(),
                ) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBioConfirm = false }) { Text(strings.cancel) }
            },
        )
    }

    // Change Master Password modal
    if (showChangeMaster) {
        var currentPw by remember { mutableStateOf("") }
        var newPw by remember { mutableStateOf("") }
        var confirmPw by remember { mutableStateOf("") }
        var modalError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!state.isBusy) showChangeMaster = false },
            title = { Text(strings.changeMasterPassword) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PasswordTextField(
                        value = currentPw,
                        onValueChange = { currentPw = it; modalError = null },
                        label = strings.currentMasterPassword,
                        showContentDescription = strings.show,
                        hideContentDescription = strings.hide,
                        enabled = !state.isBusy,
                    )
                    PasswordTextField(
                        value = newPw,
                        onValueChange = { newPw = it; modalError = null },
                        label = strings.newMasterPassword,
                        showContentDescription = strings.show,
                        hideContentDescription = strings.hide,
                        enabled = !state.isBusy,
                    )
                    PasswordTextField(
                        value = confirmPw,
                        onValueChange = { confirmPw = it; modalError = null },
                        label = strings.confirmNewMasterPassword,
                        showContentDescription = strings.show,
                        hideContentDescription = strings.hide,
                        enabled = !state.isBusy,
                    )
                    modalError?.let {
                        StatusBanner(text = it, color = DangerRose)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            when (state.changeMasterPassword(currentPw, newPw, confirmPw)) {
                                ChangePasswordResult.SUCCESS -> {
                                    changeMasterNotice = true to strings.masterPasswordChanged
                                    showChangeMaster = false
                                }
                                ChangePasswordResult.SUCCESS_BIO_RESET -> {
                                    changeMasterNotice = true to strings.masterPasswordChangedBioReset
                                    showChangeMaster = false
                                }
                                ChangePasswordResult.WRONG_CURRENT -> modalError = strings.wrongPassword
                                ChangePasswordResult.TOO_SHORT -> modalError = strings.passwordMinLengthError
                                ChangePasswordResult.MISMATCH -> modalError = strings.passwordsMismatchError
                                ChangePasswordResult.SAVE_FAILED -> modalError = strings.saveErrorBanner
                                ChangePasswordResult.LOCKED -> showChangeMaster = false
                            }
                        }
                    },
                    enabled = !state.isBusy && currentPw.isNotEmpty() && newPw.isNotEmpty() && confirmPw.isNotEmpty(),
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(strings.save)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangeMaster = false }, enabled = !state.isBusy) {
                    Text(strings.cancel)
                }
            },
        )
    }

    // Restore backup password modal (used by both SAF & Drive)
    pendingRestoreJson?.let { rawJson ->
        var backupPw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null; restoreError = null },
            title = { Text(strings.importFile) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.backupPasswordPrompt, style = MaterialTheme.typography.bodySmall)
                    PasswordTextField(
                        value = backupPw,
                        onValueChange = { backupPw = it; restoreError = null },
                        label = strings.masterPassword,
                        showContentDescription = strings.show,
                        hideContentDescription = strings.hide,
                        isError = restoreError != null,
                    )
                    restoreError?.let {
                        Text(it, color = DangerRose, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            val ok = state.importBackupJson(rawJson, backupPw)
                            if (ok) {
                                pendingRestoreJson = null
                                localStatus = true to strings.importSuccessMsg
                                driveStatus = true to strings.importSuccessMsg
                            } else {
                                restoreError = strings.wrongPassword
                            }
                        }
                    },
                    enabled = backupPw.isNotEmpty(),
                ) {
                    Text(strings.restore)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreJson = null; restoreError = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    // Confirm Drive Overwrite / Delete
    pendingDriveAction?.let { action ->
        when (action) {
            is DrivePendingAction.Overwrite -> ConfirmActionDialog(
                title = strings.confirmOverwriteTitle,
                message = action.file.name,
                confirmLabel = strings.overwrite,
                cancelLabel = strings.cancel,
                onConfirm = {
                    pendingDriveAction = null
                    scope.launch {
                        val ok = state.backupToDrive(action.file.id, action.file.name)
                        if (ok) driveStatus = true to strings.driveSavedMsg
                    }
                },
                onDismiss = { pendingDriveAction = null },
            )
            is DrivePendingAction.Delete -> ConfirmActionDialog(
                title = strings.confirmDeleteDriveTitle,
                message = action.file.name,
                confirmLabel = strings.permanentlyDelete,
                cancelLabel = strings.cancel,
                isDestructive = true,
                onConfirm = {
                    pendingDriveAction = null
                    scope.launch { state.deleteDriveBackup(action.file) }
                },
                onDismiss = { pendingDriveAction = null },
            )
        }
    }
}
