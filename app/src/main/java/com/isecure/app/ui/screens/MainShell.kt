package com.isecure.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowCircleUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.isecure.app.state.MainTab
import com.isecure.app.state.UpdateUiState
import com.isecure.app.state.VaultState
import com.isecure.app.ui.components.AppShieldLogo
import com.isecure.app.ui.theme.BrandViolet
import com.isecure.app.ui.theme.DangerRose
import com.isecure.app.ui.theme.SecureEmerald
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(state: VaultState) {
    val strings = state.strings
    val scope = rememberCoroutineScope()

    // App-appropriate hardware Back semantics: other tab -> Dashboard, Dashboard -> lock
    BackHandler {
        if (state.activeTab != MainTab.DASHBOARD) {
            state.activeTab = MainTab.DASHBOARD
            state.touch()
        } else {
            state.lock()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppShieldLogo(size = 32.dp, cornerRadius = 9.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = strings.appName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(SecureEmerald.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "AES-256",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = SecureEmerald,
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.settings.autoLockMinutes > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "${state.settings.autoLockMinutes}m",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(onClick = { state.lock() }) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = strings.lockNow,
                            )
                        }
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val items = listOf(
                        Triple(MainTab.DASHBOARD, strings.dashboard, Icons.Outlined.Dashboard),
                        Triple(MainTab.VAULT, strings.vault, Icons.Outlined.Key),
                        Triple(MainTab.GENERATOR, strings.generator, Icons.Outlined.Password),
                        Triple(MainTab.AUDIT, strings.auditTitle, Icons.Outlined.Shield),
                        Triple(MainTab.SETTINGS, strings.settingsTitle, Icons.Outlined.Settings),
                    )
                    items.forEach { (tab, label, icon) ->
                        NavigationBarItem(
                            selected = state.activeTab == tab,
                            onClick = {
                                state.activeTab = tab
                                state.touch()
                            },
                            icon = { Icon(icon, contentDescription = label) },
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Persistent P-02 save failure banner
            state.persistError?.let { msg ->
                Surface(color = DangerRose, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { state.dismissPersistError() }) {
                            Text(strings.dismiss, color = Color.White)
                        }
                    }
                }
            }

            // Dismissible update-available banner
            val update = state.updateState
            if (update is UpdateUiState.Available && !state.updateBannerDismissed) {
                Surface(
                    color = SecureEmerald.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            state.activeTab = MainTab.SETTINGS
                            state.touch()
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Outlined.ArrowCircleUp,
                            contentDescription = null,
                            tint = SecureEmerald,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${strings.updateAvailableMsg} v${update.info.version}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = SecureEmerald,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { state.updateBannerDismissed = true },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = strings.dismiss,
                                tint = SecureEmerald,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Crossfade(
                targetState = state.activeTab,
                label = "main-tabs",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { tab ->
                when (tab) {
                    MainTab.DASHBOARD -> DashboardScreen(state)
                    MainTab.VAULT -> VaultScreen(state)
                    MainTab.GENERATOR -> GeneratorScreen(state)
                    MainTab.AUDIT -> SecurityAuditScreen(state)
                    MainTab.SETTINGS -> SettingsScreen(state)
                }
            }
        }
    }

    // One-time post-password-unlock biometric enrollment offer
    if (state.bioOfferSecret != null) {
        AlertDialog(
            onDismissRequest = { state.dismissBioOffer() },
            icon = {
                Icon(
                    Icons.Outlined.Fingerprint,
                    contentDescription = null,
                    tint = BrandViolet,
                    modifier = Modifier.size(28.dp),
                )
            },
            title = { Text(strings.biometricSetting) },
            text = { Text(strings.biometricSettingDesc, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(onClick = { scope.launch { state.acceptBioOffer() } }) {
                    Text(strings.biometricUnlockBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { state.dismissBioOffer() }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}
