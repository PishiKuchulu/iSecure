package com.isecure.app.core.model

import kotlinx.serialization.Serializable

/**
 * Entry categories matching the web/Capacitor v2.0.8 wire values.
 */
enum class EntryType(val wireValue: String) {
    WEBSITE("website"),
    EMAIL("email"),
    BANK("bank"),
    SOCIAL("social"),
    GAMING("gaming"),
    CRYPTO("crypto"),
    LICENSE("license"),
    NOTE("note"),
    CUSTOM("custom");

    companion object {
        fun fromWire(value: String?): EntryType =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: CUSTOM
    }
}

enum class AppTheme(val wireValue: String) {
    LIGHT("light"),
    DARK("dark"),
    AMOLED("amoled"),
    SYSTEM("system");

    companion object {
        fun fromWire(value: String?): AppTheme =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) } ?: DARK
    }
}

@Serializable
data class PasswordHistoryItem(
    val id: String = "",
    val password: String = "",
    val changedAt: String = "",
)

@Serializable
data class CustomField(
    val label: String = "",
    val value: String = "",
    val isSecret: Boolean = false,
)

/**
 * Wire model matching `src/types.ts` identically so vaults written by
 * v2.0.8 (Capacitor/web) and KMP open seamlessly here and vice versa.
 * Defensive defaults honor AUD-011 for sparse or hand-edited payloads.
 */
@Serializable
data class VaultEntry(
    val id: String = "",
    val title: String = "",
    val username: String = "",
    val password: String? = null,
    val url: String? = null,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    val category: String = "Personal",
    val isFavorite: Boolean = false,
    val isTrash: Boolean = false,
    val deletedAt: String? = null,
    val createdDate: String = "",
    val modifiedDate: String = "",
    val entryType: String = EntryType.WEBSITE.wireValue,
    val history: List<PasswordHistoryItem> = emptyList(),
    val customFields: List<CustomField>? = null,
)

@Serializable
data class VaultPayload(
    val entries: List<VaultEntry> = emptyList(),
    val customCategories: List<String> = emptyList(),
    val lastBackupTime: String? = null,
)

/**
 * Encrypted envelope v2 — byte-for-byte identical shape to
 * `EncryptedVaultEnvelope` in `src/crypto.ts`.
 */
@Serializable
data class EncryptedVaultEnvelope(
    val version: Int,
    val kdf: String,
    val iterations: Int,
    val salt: String,
    val iv: String,
    val ciphertext: String,
) {
    fun isValid(): Boolean =
        version == 2 &&
            kdf == "PBKDF2-SHA256" &&
            iterations in MIN_ITERATIONS..MAX_ITERATIONS &&
            salt.isNotEmpty() &&
            iv.isNotEmpty() &&
            ciphertext.isNotEmpty()

    companion object {
        const val MIN_ITERATIONS = 1_000
        const val MAX_ITERATIONS = 10_000_000
    }
}

data class UserSettings(
    val theme: AppTheme = AppTheme.DARK,
    val language: String = "en",
    val autoLockMinutes: Int = 5,
    val clipboardClearSeconds: Int = 30,
    val screenshotProtection: Boolean = true,
) {
    companion object {
        val VALID_AUTO_LOCK = listOf(0, 1, 5, 15, 30)
        val VALID_CLIPBOARD_CLEAR = listOf(0, 15, 30, 60)
    }
}

val DEFAULT_CATEGORIES: List<String> = listOf(
    "Banking",
    "Social Media",
    "Email",
    "Work",
    "Shopping",
    "Gaming",
    "Crypto",
    "Personal",
    "Other",
)
