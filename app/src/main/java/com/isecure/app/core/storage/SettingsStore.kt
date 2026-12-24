package com.isecure.app.core.storage

import android.content.Context
import com.isecure.app.core.model.AppTheme
import com.isecure.app.core.model.UserSettings

interface SettingsStore {
    fun loadSettings(): UserSettings
    fun saveSettings(settings: UserSettings)
    fun getBoolean(key: String, default: Boolean = false): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
}

class SharedPrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadSettings(): UserSettings {
        val theme = AppTheme.fromWire(prefs.getString(KEY_THEME, AppTheme.DARK.wireValue))
        val language = prefs.getString(KEY_LANGUAGE, "en") ?: "en"
        val autoLock = prefs.getInt(KEY_AUTO_LOCK, 5)
            .takeIf { it in UserSettings.VALID_AUTO_LOCK } ?: 5
        val clipClear = prefs.getInt(KEY_CLIPBOARD_CLEAR, 30)
            .takeIf { it in UserSettings.VALID_CLIPBOARD_CLEAR } ?: 30
        val screenshotProtection = prefs.getBoolean(KEY_SCREENSHOT_PROTECTION, true)
        return UserSettings(
            theme = theme,
            language = language,
            autoLockMinutes = autoLock,
            clipboardClearSeconds = clipClear,
            screenshotProtection = screenshotProtection,
        )
    }

    override fun saveSettings(settings: UserSettings) {
        prefs.edit()
            .putString(KEY_THEME, settings.theme.wireValue)
            .putString(KEY_LANGUAGE, settings.language)
            .putInt(KEY_AUTO_LOCK, settings.autoLockMinutes)
            .putInt(KEY_CLIPBOARD_CLEAR, settings.clipboardClearSeconds)
            .putBoolean(KEY_SCREENSHOT_PROTECTION, settings.screenshotProtection)
            .apply()
    }

    override fun getBoolean(key: String, default: Boolean): Boolean =
        prefs.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        const val PREFS_NAME = "isecure_settings"
        const val KEY_THEME = "theme"
        const val KEY_LANGUAGE = "language"
        const val KEY_AUTO_LOCK = "autoLockMinutes"
        const val KEY_CLIPBOARD_CLEAR = "clipboardClearSeconds"
        const val KEY_SCREENSHOT_PROTECTION = "screenshotProtection"
        const val KEY_BIOMETRIC_ENABLED = "biometricEnabled"
        const val KEY_BIO_OFFER_DISMISSED = "bioOfferDismissed"
    }
}
