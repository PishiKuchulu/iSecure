package com.isecure.app.core.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

interface ClipboardService {
    fun copy(text: String, isSensitive: Boolean = true): Boolean
    fun currentText(): String?
    fun clear()
}

class AndroidClipboardService(context: Context) : ClipboardService {
    private val appContext = context.applicationContext
    private val manager =
        appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    override fun copy(text: String, isSensitive: Boolean): Boolean = try {
        val clip = ClipData.newPlainText("iSecure", text)
        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        manager.setPrimaryClip(clip)
        true
    } catch (_: Exception) {
        false
    }

    override fun currentText(): String? {
        return try {
            val clip = manager.primaryClip ?: return null
            if (clip.itemCount == 0) return null
            clip.getItemAt(0).coerceToText(appContext)?.toString()
        } catch (_: Exception) {
            null
        }
    }

    override fun clear() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                manager.clearPrimaryClip()
            } else {
                manager.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        } catch (_: Exception) {
            try {
                manager.setPrimaryClip(ClipData.newPlainText("", ""))
            } catch (_: Exception) {
                // Best effort only
            }
        }
    }
}
