package com.isecure.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.isecure.app.state.VaultScreen
import com.isecure.app.state.VaultState
import com.isecure.app.ui.screens.CorruptVaultScreen
import com.isecure.app.ui.screens.LoadingScreen
import com.isecure.app.ui.screens.MainShell
import com.isecure.app.ui.screens.SetupScreen
import com.isecure.app.ui.screens.UnlockScreen
import com.isecure.app.ui.theme.ISecureTheme
import kotlinx.coroutines.delay

@Composable
fun ISecureRoot(
    state: VaultState,
    onExitApp: () -> Unit,
) {
    LaunchedEffect(Unit) {
        state.initialize()
        // One silent update check per launch
        state.checkForUpdate(silent = true)
    }

    LaunchedEffect(state.screen) {
        while (state.screen == VaultScreen.MAIN) {
            delay(5_000L)
            state.checkAutoLock()
        }
    }

    val strings = state.strings
    val layoutDirection = if (strings.isRTL) LayoutDirection.Rtl else LayoutDirection.Ltr

    // Exit cleanly when pressing Back on locked/setup/corrupt screens
    BackHandler(enabled = state.screen != VaultScreen.MAIN) {
        onExitApp()
    }

    ISecureTheme(appTheme = state.settings.theme) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when (state.screen) {
                        VaultScreen.LOADING -> LoadingScreen()
                        VaultScreen.SETUP -> SetupScreen(state)
                        VaultScreen.UNLOCK -> UnlockScreen(state)
                        VaultScreen.CORRUPT -> CorruptVaultScreen(state)
                        VaultScreen.MAIN -> MainShell(state)
                    }
                }
            }
        }
    }
}
