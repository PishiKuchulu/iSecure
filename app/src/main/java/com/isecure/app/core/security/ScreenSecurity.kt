package com.isecure.app.core.security

import android.app.Activity
import android.view.WindowManager

object ScreenSecurity {
    /**
     * Enables or clears OS-level `FLAG_SECURE` (blocks screenshots, screen
     * recording, and recent-apps thumbnails). Safe to call from any thread.
     */
    fun applyScreenshotProtection(activity: Activity, enabled: Boolean) {
        activity.runOnUiThread {
            if (enabled) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }
}
