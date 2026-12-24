package com.isecure.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.isecure.app.core.i18n.SUPPORTED_LOCALES
import com.isecure.app.core.logic.VaultLogic
import com.isecure.app.state.VaultState
import com.isecure.app.ui.components.AppShieldLogo
import com.isecure.app.ui.components.PasswordTextField
import com.isecure.app.ui.components.StatusBanner
import com.isecure.app.ui.theme.DangerRose
import com.isecure.app.ui.theme.SecureEmerald
import com.isecure.app.ui.theme.WarnAmber
import kotlinx.coroutines.launch

@Composable
fun LanguagePickerButton(state: VaultState, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val current = SUPPORTED_LOCALES.firstOrNull { it.code == state.settings.language }
        ?: SUPPORTED_LOCALES.first()
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(current.displayName, style = MaterialTheme.typography.labelMedium)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SUPPORTED_LOCALES.forEach { loc ->
                DropdownMenuItem(
                    text = { Text(loc.displayName) },
                    onClick = {
                        expanded = false
                        state.updateSettings(state.settings.copy(language = loc.code))
                    },
                )
            }
        }
    }
}

@Composable
fun SetupScreen(state: VaultState) {
    val strings = state.strings
    val scope = rememberCoroutineScope()
    var secret by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val check = VaultLogic.validateMasterPassword(secret)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            LanguagePickerButton(state)
        }

        Spacer(Modifier.height(20.dp))
        AppShieldLogo(size = 64.dp, cornerRadius = 18.dp)
        Spacer(Modifier.height(14.dp))
        Text(strings.appName, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            strings.setupVault,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(20.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = WarnAmber.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.3f)),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = WarnAmber,
                    modifier = Modifier.size(20.dp).padding(top = 2.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    strings.masterPasswordSetupText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        PasswordTextField(
            value = secret,
            onValueChange = {
                secret = it
                errorMsg = null
            },
            label = strings.masterPassword,
            showContentDescription = strings.show,
            hideContentDescription = strings.hide,
            enabled = !state.isBusy,
        )
        Spacer(Modifier.height(12.dp))
        PasswordTextField(
            value = confirm,
            onValueChange = {
                confirm = it
                errorMsg = null
            },
            label = strings.masterPasswordConfirm,
            showContentDescription = strings.show,
            hideContentDescription = strings.hide,
            enabled = !state.isBusy,
        )

        if (secret.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ChecklistRow(check.hasMinLength, "12+ (${check.length})")
                    ChecklistRow(check.hasUpper, "A-Z")
                    ChecklistRow(check.hasLower, "a-z")
                    ChecklistRow(check.hasNumber, "0-9")
                    ChecklistRow(check.hasSymbol, "!@#$...")
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(strings.genEntropy, style = MaterialTheme.typography.labelSmall)
                        Text(
                            "${check.entropy} bits",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }

        errorMsg?.let {
            Spacer(Modifier.height(12.dp))
            StatusBanner(text = it, color = DangerRose)
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                scope.launch {
                    val err = state.setupVault(secret, confirm)
                    if (err != null) errorMsg = err
                }
            },
            enabled = !state.isBusy && secret.isNotEmpty() && confirm.isNotEmpty(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(10.dp))
                Text(strings.derivingKeyMsg, style = MaterialTheme.typography.labelLarge)
            } else {
                Text(strings.setupVault, style = MaterialTheme.typography.labelLarge)
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            strings.zeroKnowledgeDesc,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChecklistRow(ok: Boolean, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (ok) SecureEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) SecureEmerald else Color.Unspecified,
        )
    }
}
