package com.isecure.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.isecure.app.state.VaultState
import com.isecure.app.ui.components.AppShieldLogo
import com.isecure.app.ui.components.ConfirmActionDialog
import com.isecure.app.ui.components.PasswordTextField
import com.isecure.app.ui.components.StatusBanner
import com.isecure.app.ui.theme.DangerRose
import com.isecure.app.ui.theme.WarnAmber
import kotlinx.coroutines.launch

@Composable
fun UnlockScreen(state: VaultState) {
    val strings = state.strings
    val scope = rememberCoroutineScope()
    var secret by remember { mutableStateOf("") }
    var showResetDialog by remember { mutableStateOf(false) }

    // Trigger one biometric prompt per lock episode automatically
    LaunchedEffect(state.biometricUnlockAvailable) {
        if (state.biometricUnlockAvailable) {
            state.unlockWithBiometric()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            LanguagePickerButton(state)
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppShieldLogo(size = 68.dp, cornerRadius = 18.dp)
            Spacer(Modifier.height(16.dp))
            Text(strings.appName, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                strings.enterMasterPassword,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(24.dp))

            state.biometricNotice?.let { notice ->
                StatusBanner(
                    text = notice,
                    color = WarnAmber,
                    actionLabel = strings.dismiss,
                    onAction = { state.clearBiometricNotice() },
                )
                Spacer(Modifier.height(12.dp))
            }

            PasswordTextField(
                value = secret,
                onValueChange = { secret = it },
                label = strings.masterPassword,
                showContentDescription = strings.show,
                hideContentDescription = strings.hide,
                isError = state.unlockError,
                enabled = !state.isBusy,
            )

            if (state.unlockError) {
                Spacer(Modifier.height(10.dp))
                val attemptsSuffix = if (state.failedAttempts >= 3) " (${state.failedAttempts})" else ""
                StatusBanner(text = strings.wrongPassword + attemptsSuffix, color = DangerRose)
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    val candidate = secret
                    scope.launch {
                        val ok = state.unlock(candidate, fromPasswordForm = true)
                        if (ok) secret = ""
                    }
                },
                enabled = !state.isBusy && secret.isNotEmpty(),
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
                    Text(strings.decryptingMsg)
                } else {
                    Text(strings.unlock)
                }
            }

            if (state.biometricUnlockAvailable) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { scope.launch { state.unlockWithBiometric() } },
                    enabled = !state.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(strings.biometricUnlockBtn)
                }
            }
        }

        TextButton(
            onClick = { showResetDialog = true },
        ) {
            Icon(
                Icons.Outlined.RestartAlt,
                contentDescription = null,
                tint = DangerRose,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(strings.resetLocalVault, color = DangerRose, style = MaterialTheme.typography.labelMedium)
        }
    }

    if (showResetDialog) {
        ConfirmActionDialog(
            title = strings.resetLocalVault,
            message = strings.resetLocalVaultDesc,
            confirmLabel = strings.permanentlyDelete,
            cancelLabel = strings.cancel,
            isDestructive = true,
            onConfirm = {
                showResetDialog = false
                state.resetLocalVault()
            },
            onDismiss = { showResetDialog = false },
        )
    }
}
