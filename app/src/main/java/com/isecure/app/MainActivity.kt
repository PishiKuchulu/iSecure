package com.isecure.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.isecure.app.core.security.ScreenSecurity
import com.isecure.app.state.VaultState
import com.isecure.app.ui.ISecureRoot

class MainActivity : FragmentActivity() {
    private var vaultState: VaultState? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Secure-by-default before user settings finish loading.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        val container = AppContainer(this)

        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> {
                        if (!isChangingConfigurations) {
                            vaultState?.onAppBackgrounded()
                        }
                    }
                    Lifecycle.Event.ON_RESUME -> {
                        vaultState?.onHostResumed()
                    }
                    else -> Unit
                }
            },
        )

        setContent {
            val scope = rememberCoroutineScope()
            val state = remember {
                vaultState ?: VaultState(container, scope).also { vaultState = it }
            }

            LaunchedEffect(state.settings.screenshotProtection) {
                ScreenSecurity.applyScreenshotProtection(
                    this@MainActivity,
                    state.settings.screenshotProtection,
                )
            }

            ISecureRoot(
                state = state,
                onExitApp = { finish() },
            )
        }
    }
}
