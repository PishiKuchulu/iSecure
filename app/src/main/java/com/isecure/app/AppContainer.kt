package com.isecure.app

import android.content.Context
import androidx.fragment.app.FragmentActivity
import com.isecure.app.core.crypto.JvmVaultCipher
import com.isecure.app.core.crypto.VaultCipher
import com.isecure.app.core.drive.AndroidDriveAuthManager
import com.isecure.app.core.drive.DriveAuthProvider
import com.isecure.app.core.drive.HttpTransport
import com.isecure.app.core.drive.JvmHttpTransport
import com.isecure.app.core.files.FileExchange
import com.isecure.app.core.files.SafFileExchange
import com.isecure.app.core.logic.RandomSource
import com.isecure.app.core.logic.SecureRandomSource
import com.isecure.app.core.security.AndroidBiometricService
import com.isecure.app.core.security.AndroidClipboardService
import com.isecure.app.core.security.BiometricService
import com.isecure.app.core.security.ClipboardService
import com.isecure.app.core.storage.FileVaultStore
import com.isecure.app.core.storage.SettingsStore
import com.isecure.app.core.storage.SharedPrefsSettingsStore
import com.isecure.app.core.storage.VaultStore
import com.isecure.app.core.update.AndroidAppUpdater
import com.isecure.app.core.update.UpdateService
import com.isecure.app.state.AppServices

/**
 * Activity-scoped service container. Must be instantiated inside
 * `onCreate()` before `setContent {}` so ActivityResult launchers
 * (SAF and Google Drive OAuth) are registered before STARTED.
 */
class AppContainer(activity: FragmentActivity) : AppServices {
    private val appContext: Context = activity.applicationContext

    override val cipher: VaultCipher = JvmVaultCipher
    override val vaultStore: VaultStore = FileVaultStore(appContext.filesDir, cipher)
    override val settingsStore: SettingsStore = SharedPrefsSettingsStore(appContext)
    override val clipboard: ClipboardService = AndroidClipboardService(appContext)
    override val random: RandomSource = SecureRandomSource()
    override val fileExchange: FileExchange = SafFileExchange(activity)
    override val httpTransport: HttpTransport = JvmHttpTransport()
    override val driveAuth: DriveAuthProvider = AndroidDriveAuthManager(activity)
    override val biometric: BiometricService = AndroidBiometricService(activity)
    override val updater: UpdateService = AndroidAppUpdater(appContext, httpTransport)
}
