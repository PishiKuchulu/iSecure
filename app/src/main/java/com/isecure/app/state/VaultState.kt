package com.isecure.app.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.isecure.app.core.crypto.VaultCipher
import com.isecure.app.core.crypto.VaultCrypto
import com.isecure.app.core.drive.DriveAuthExpiredException
import com.isecure.app.core.drive.DriveAuthProvider
import com.isecure.app.core.drive.DriveBackupFile
import com.isecure.app.core.drive.DriveBackupService
import com.isecure.app.core.drive.DriveUserProfile
import com.isecure.app.core.drive.HttpTransport
import com.isecure.app.core.files.FileExchange
import com.isecure.app.core.i18n.Strings
import com.isecure.app.core.i18n.stringsFor
import com.isecure.app.core.logic.RandomSource
import com.isecure.app.core.logic.VaultLogic
import com.isecure.app.core.model.EncryptedVaultEnvelope
import com.isecure.app.core.model.PasswordHistoryItem
import com.isecure.app.core.model.UserSettings
import com.isecure.app.core.model.VaultEntry
import com.isecure.app.core.model.VaultPayload
import com.isecure.app.core.security.BiometricRetrieveResult
import com.isecure.app.core.security.BiometricService
import com.isecure.app.core.security.BiometricStoreResult
import com.isecure.app.core.security.ClipboardService
import com.isecure.app.core.storage.SettingsStore
import com.isecure.app.core.storage.SharedPrefsSettingsStore
import com.isecure.app.core.storage.VaultLoadResult
import com.isecure.app.core.storage.VaultStore
import com.isecure.app.core.update.InstallResult
import com.isecure.app.core.update.UpdateCheckResult
import com.isecure.app.core.update.UpdateInfo
import com.isecure.app.core.update.UpdateService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant

enum class VaultScreen { LOADING, SETUP, UNLOCK, MAIN, CORRUPT }

enum class MainTab { DASHBOARD, VAULT, GENERATOR, AUDIT, SETTINGS }

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateUiState
    data class Ready(val info: UpdateInfo, val path: String) : UpdateUiState
    data class NeedsPermission(val info: UpdateInfo, val path: String) : UpdateUiState
    data class Error(val message: String) : UpdateUiState
}

enum class ChangePasswordResult {
    SUCCESS,
    SUCCESS_BIO_RESET,
    WRONG_CURRENT,
    TOO_SHORT,
    MISMATCH,
    SAVE_FAILED,
    LOCKED,
}

interface AppServices {
    val vaultStore: VaultStore
    val settingsStore: SettingsStore
    val clipboard: ClipboardService
    val random: RandomSource
    val cipher: VaultCipher
    val fileExchange: FileExchange
    val httpTransport: HttpTransport
    val driveAuth: DriveAuthProvider
    val biometric: BiometricService
    val updater: UpdateService
}

class VaultState(
    private val services: AppServices,
    private val scope: CoroutineScope,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockNowMs: () -> Long = { System.currentTimeMillis() },
    private val clockNowInstant: () -> Instant = { Instant.now() },
    private val kdfIterations: Int = VaultCrypto.DEFAULT_KDF_ITERATIONS,
) {
    var screen by mutableStateOf(VaultScreen.LOADING)
        private set
    var activeTab by mutableStateOf(MainTab.DASHBOARD)
    var settings by mutableStateOf(UserSettings())
        private set
    var entries by mutableStateOf<List<VaultEntry>>(emptyList())
        private set
    var customCategories by mutableStateOf<List<String>>(emptyList())
        private set
    var lastBackupTime by mutableStateOf<String?>(null)
        private set
    var persistError by mutableStateOf<String?>(null)
        private set
    var unlockError by mutableStateOf(false)
        private set
    var failedAttempts by mutableIntStateOf(0)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var pendingVaultEntryId by mutableStateOf<String?>(null)

    // Biometric state
    var biometricAvailable by mutableStateOf(false)
        private set
    var biometricEnabled by mutableStateOf(false)
        private set
    var bioOfferSecret by mutableStateOf<String?>(null)
        private set
    var biometricNotice by mutableStateOf<String?>(null)
        private set

    // Clipboard state (module/state level so navigating away never stops auto-clear)
    var clipboardCountdown by mutableIntStateOf(0)
        private set
    var lastCopyFailed by mutableStateOf(false)
        private set
    private var lastCopied: String? = null
    private var clipboardJob: Job? = null

    // Google Drive state (access token lives strictly in RAM)
    private val driveService = DriveBackupService(services.httpTransport)
    private var driveToken: String? = null
    var driveUser by mutableStateOf<DriveUserProfile?>(null)
        private set
    var driveBackups by mutableStateOf<List<DriveBackupFile>>(emptyList())
        private set
    var driveBusy by mutableStateOf(false)
        private set
    var driveError by mutableStateOf<String?>(null)
        private set

    // In-app updater state
    var updateState by mutableStateOf<UpdateUiState>(UpdateUiState.Idle)
        private set
    var updateBannerDismissed by mutableStateOf(false)

    // Volatile crypto session state (never persisted)
    private var storedEnvelope: EncryptedVaultEnvelope? = null
    private var sessionKey: ByteArray? = null
    private var sessionSalt: String? = null
    private var sessionIterations: Int = kdfIterations
    private val saveMutex = Mutex()
    private var lastActivityMs: Long = clockNowMs()
    private var autoLockSuppressedUntilMs: Long = 0L

    val strings: Strings get() = stringsFor(settings.language)
    val isUnlocked: Boolean get() = screen == VaultScreen.MAIN
    val random: RandomSource get() = services.random
    val driveSignedIn: Boolean get() = driveToken != null
    val appVersion: String get() = services.updater.currentVersion()
    val biometricUnlockAvailable: Boolean
        get() = biometricAvailable && biometricEnabled && services.biometric.hasStoredSecret()

    suspend fun initialize() {
        settings = services.settingsStore.loadSettings()
        biometricAvailable = services.biometric.isAvailable()
        val bioFlag = services.settingsStore.getBoolean(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED)
        biometricEnabled = biometricAvailable && bioFlag && services.biometric.hasStoredSecret()
        if (bioFlag && !biometricEnabled) {
            services.settingsStore.remove(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED)
        }

        val loadResult = withContext(ioDispatcher) { services.vaultStore.load() }
        when (loadResult) {
            is VaultLoadResult.Ok -> {
                storedEnvelope = loadResult.envelope
                screen = VaultScreen.UNLOCK
            }
            VaultLoadResult.Empty -> {
                storedEnvelope = null
                screen = VaultScreen.SETUP
            }
            VaultLoadResult.Corrupt -> {
                storedEnvelope = null
                screen = VaultScreen.CORRUPT
            }
        }
    }

    fun updateSettings(next: UserSettings) {
        settings = next
        services.settingsStore.saveSettings(next)
        touch()
    }

    fun touch() {
        lastActivityMs = clockNowMs()
    }

    fun suppressAutoLock(seconds: Long) {
        val candidate = clockNowMs() + seconds * 1_000L
        if (candidate > autoLockSuppressedUntilMs) {
            autoLockSuppressedUntilMs = candidate
        }
    }

    fun clearAutoLockSuppression() {
        autoLockSuppressedUntilMs = 0L
    }

    fun onAppBackgrounded() {
        if (isUnlocked && clockNowMs() >= autoLockSuppressedUntilMs) {
            lock()
        }
    }

    fun onHostResumed() {
        services.driveAuth.onHostResumed()
    }

    fun checkAutoLock() {
        if (!isUnlocked || settings.autoLockMinutes <= 0) return
        val now = clockNowMs()
        if (now < autoLockSuppressedUntilMs) return
        val elapsedMs = now - lastActivityMs
        if (elapsedMs >= settings.autoLockMinutes * 60_000L) {
            lock()
        }
    }

    // ---- Setup / Unlock / Lock ----

    suspend fun setupVault(secret: String, confirm: String): String? {
        if (isBusy) return null
        val check = VaultLogic.validateMasterPassword(secret)
        if (!check.hasMinLength) return strings.passwordMinLengthError
        if (secret != confirm) return strings.passwordsMismatchError

        isBusy = true
        return try {
            val payload = VaultPayload()
            // Single PBKDF2 derivation (avoids double 600k iterations!)
            val (envelope, key) = withContext(computeDispatcher) {
                services.cipher.createNewVault(payload, secret, kdfIterations)
            }
            withContext(ioDispatcher) {
                services.vaultStore.save(services.cipher.envelopeToJson(envelope))
            }
            beginSession(envelope, key, payload)
            null
        } catch (e: Exception) {
            e.message ?: strings.saveErrorBanner
        } finally {
            isBusy = false
        }
    }

    suspend fun unlock(secret: String, fromPasswordForm: Boolean = true): Boolean {
        val envelope = storedEnvelope ?: return false
        if (isBusy || secret.isEmpty()) return false
        isBusy = true
        unlockError = false
        biometricNotice = null
        return try {
            val (payload, key) = withContext(computeDispatcher) {
                services.cipher.decryptEnvelopeWithKey(envelope, secret)
            }
            val purged = VaultLogic.purgeExpiredTrash(payload.entries, clockNowInstant())
            val effective = payload.copy(entries = purged)
            beginSession(envelope, key, effective)
            failedAttempts = 0
            if (purged.size != payload.entries.size) {
                persistAsync()
            }
            if (
                fromPasswordForm &&
                biometricAvailable &&
                !biometricEnabled &&
                !services.settingsStore.getBoolean(SharedPrefsSettingsStore.KEY_BIO_OFFER_DISMISSED)
            ) {
                bioOfferSecret = secret
            }
            true
        } catch (_: Exception) {
            failedAttempts += 1
            unlockError = true
            false
        } finally {
            isBusy = false
        }
    }

    private fun beginSession(
        envelope: EncryptedVaultEnvelope,
        key: ByteArray,
        payload: VaultPayload,
    ) {
        VaultCrypto.wipe(sessionKey)
        storedEnvelope = envelope
        sessionKey = key
        sessionSalt = envelope.salt
        sessionIterations = envelope.iterations
        entries = payload.entries
        customCategories = payload.customCategories
        lastBackupTime = payload.lastBackupTime
        activeTab = MainTab.DASHBOARD
        screen = VaultScreen.MAIN
        persistError = null
        touch()
    }

    fun lock() {
        clearClipboardIfOurs()
        VaultCrypto.wipe(sessionKey)
        sessionKey = null
        sessionSalt = null
        sessionIterations = kdfIterations
        bioOfferSecret = null
        entries = emptyList()
        customCategories = emptyList()
        lastBackupTime = null
        pendingVaultEntryId = null
        unlockError = false
        screen = if (storedEnvelope != null) VaultScreen.UNLOCK else VaultScreen.SETUP
    }

    fun resetLocalVault() {
        services.vaultStore.delete()
        services.biometric.clearSecret()
        services.settingsStore.remove(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED)
        services.settingsStore.remove(SharedPrefsSettingsStore.KEY_BIO_OFFER_DISMISSED)
        biometricEnabled = false
        biometricNotice = null
        storedEnvelope = null
        failedAttempts = 0
        lock()
        screen = VaultScreen.SETUP
    }

    fun eraseCorruptVault() {
        resetLocalVault()
    }

    // ---- Change Master Password ----

    suspend fun changeMasterPassword(
        currentSecret: String,
        newSecret: String,
        confirmNewSecret: String,
    ): ChangePasswordResult {
        val envelope = storedEnvelope ?: return ChangePasswordResult.LOCKED
        if (sessionKey == null) return ChangePasswordResult.LOCKED
        if (!VaultLogic.validateMasterPassword(newSecret).hasMinLength) {
            return ChangePasswordResult.TOO_SHORT
        }
        if (newSecret != confirmNewSecret) return ChangePasswordResult.MISMATCH

        isBusy = true
        return try {
            val verified = try {
                withContext(computeDispatcher) {
                    services.cipher.decryptEnvelope(envelope, currentSecret)
                }
                true
            } catch (_: Exception) {
                false
            }
            if (!verified) return ChangePasswordResult.WRONG_CURRENT

            val payload = VaultPayload(entries, customCategories, lastBackupTime)
            val (newEnvelope, newKey) = withContext(computeDispatcher) {
                services.cipher.createNewVault(payload, newSecret, kdfIterations)
            }
            val saved = saveMutex.withLock {
                try {
                    withContext(ioDispatcher) {
                        services.vaultStore.save(services.cipher.envelopeToJson(newEnvelope))
                    }
                    true
                } catch (_: Exception) {
                    false
                }
            }
            if (!saved) {
                VaultCrypto.wipe(newKey)
                persistError = strings.saveErrorBanner
                return ChangePasswordResult.SAVE_FAILED
            }

            VaultCrypto.wipe(sessionKey)
            sessionKey = newKey
            sessionSalt = newEnvelope.salt
            sessionIterations = newEnvelope.iterations
            storedEnvelope = newEnvelope
            persistError = null

            val bioWasEnabled = biometricEnabled
            if (bioWasEnabled || services.biometric.hasStoredSecret()) {
                services.biometric.clearSecret()
                services.settingsStore.remove(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED)
                biometricEnabled = false
            }
            touch()
            if (bioWasEnabled) ChangePasswordResult.SUCCESS_BIO_RESET else ChangePasswordResult.SUCCESS
        } finally {
            isBusy = false
        }
    }

    // ---- Biometric ----

    suspend fun acceptBioOffer() {
        val secret = bioOfferSecret ?: return
        bioOfferSecret = null
        val result = services.biometric.storeSecret(
            secret = secret,
            title = strings.biometricPromptTitle,
            subtitle = strings.biometricPromptSubtitle,
            cancelLabel = strings.cancel,
        )
        when (result) {
            BiometricStoreResult.Success -> {
                biometricEnabled = true
                services.settingsStore.putBoolean(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED, true)
                biometricNotice = null
            }
            BiometricStoreResult.KeyInvalidated -> {
                biometricNotice = strings.biometricInvalidatedMsg
            }
            else -> {
                // Cancelled or error: user can enable later from Settings.
            }
        }
    }

    fun dismissBioOffer() {
        bioOfferSecret = null
        services.settingsStore.putBoolean(SharedPrefsSettingsStore.KEY_BIO_OFFER_DISMISSED, true)
    }

    suspend fun unlockWithBiometric(): Boolean {
        if (isBusy) return false
        return when (
            val result = services.biometric.retrieveSecret(
                title = strings.biometricPromptTitle,
                subtitle = strings.biometricPromptSubtitle,
                cancelLabel = strings.cancel,
            )
        ) {
            is BiometricRetrieveResult.Success -> {
                val ok = unlock(result.secret, fromPasswordForm = false)
                if (!ok) {
                    disableBiometric()
                    unlockError = false
                    biometricNotice = strings.biometricInvalidatedMsg
                }
                ok
            }
            BiometricRetrieveResult.KeyInvalidated -> {
                disableBiometric()
                biometricNotice = strings.biometricInvalidatedMsg
                false
            }
            BiometricRetrieveResult.Cancelled -> false
            is BiometricRetrieveResult.Error -> {
                biometricNotice = result.message
                false
            }
        }
    }

    suspend fun enableBiometric(candidateSecret: String): String? {
        val envelope = storedEnvelope ?: return strings.wrongPassword
        val opens = try {
            withContext(computeDispatcher) {
                services.cipher.decryptEnvelope(envelope, candidateSecret)
            }
            true
        } catch (_: Exception) {
            false
        }
        if (!opens) return strings.wrongPassword

        return when (
            val result = services.biometric.storeSecret(
                secret = candidateSecret,
                title = strings.biometricPromptTitle,
                subtitle = strings.biometricPromptSubtitle,
                cancelLabel = strings.cancel,
            )
        ) {
            BiometricStoreResult.Success -> {
                biometricEnabled = true
                services.settingsStore.putBoolean(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED, true)
                biometricNotice = null
                null
            }
            BiometricStoreResult.Cancelled -> null
            BiometricStoreResult.KeyInvalidated -> strings.biometricInvalidatedMsg
            is BiometricStoreResult.Error -> result.message
        }
    }

    fun disableBiometric() {
        services.biometric.clearSecret()
        biometricEnabled = false
        services.settingsStore.remove(SharedPrefsSettingsStore.KEY_BIOMETRIC_ENABLED)
    }

    fun clearBiometricNotice() {
        biometricNotice = null
    }

    // ---- Persistence (serialized, off main thread, P-02 safe) ----

    private fun persistAsync(): Job = scope.launch {
        persistSuspend()
    }

    internal suspend fun persistSuspend(): Boolean {
        val keySnapshot = sessionKey?.copyOf() ?: return false
        val saltSnapshot = sessionSalt ?: run {
            VaultCrypto.wipe(keySnapshot)
            return false
        }
        val iterSnapshot = sessionIterations
        val payload = VaultPayload(entries, customCategories, lastBackupTime)

        return try {
            saveMutex.withLock {
                val envelope = withContext(computeDispatcher) {
                    services.cipher.encryptPayloadWithKey(payload, keySnapshot, saltSnapshot, iterSnapshot)
                }
                val json = services.cipher.envelopeToJson(envelope)
                withContext(ioDispatcher) {
                    services.vaultStore.save(json)
                }
                // Advance authoritative ref ONLY after write actually succeeds (P-02).
                storedEnvelope = envelope
                persistError = null
            }
            true
        } catch (_: Exception) {
            persistError = strings.saveErrorBanner
            false
        } finally {
            VaultCrypto.wipe(keySnapshot)
        }
    }

    fun dismissPersistError() {
        persistError = null
    }

    // ---- Vault CRUD ----

    fun addEntry(draft: VaultEntry) {
        val now = clockNowInstant().toString()
        val entry = draft.copy(
            id = VaultLogic.generateSecureId(services.random, "item"),
            createdDate = now,
            modifiedDate = now,
            isTrash = false,
            deletedAt = null,
            history = emptyList(),
        )
        entries = listOf(entry) + entries
        persistAsync()
        touch()
    }

    fun editEntry(id: String, updated: VaultEntry) {
        val now = clockNowInstant().toString()
        entries = entries.map { entry ->
            if (entry.id != id) return@map entry
            val history = entry.history.toMutableList()
            val oldPw = entry.password.orEmpty()
            val newPw = updated.password.orEmpty()
            if (oldPw.isNotEmpty() && newPw != oldPw) {
                history.add(
                    PasswordHistoryItem(
                        id = VaultLogic.generateSecureId(services.random, "hist"),
                        password = oldPw,
                        changedAt = now,
                    ),
                )
            }
            updated.copy(
                id = entry.id,
                createdDate = entry.createdDate,
                isTrash = entry.isTrash,
                deletedAt = entry.deletedAt,
                history = history,
                modifiedDate = now,
            )
        }
        persistAsync()
        touch()
    }

    fun toggleFavorite(id: String) {
        entries = entries.map {
            if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it
        }
        persistAsync()
        touch()
    }

    fun trashEntry(id: String) {
        val now = clockNowInstant().toString()
        entries = entries.map {
            if (it.id == id) it.copy(isTrash = true, deletedAt = now) else it
        }
        persistAsync()
        touch()
    }

    fun restoreEntry(id: String) {
        entries = entries.map {
            if (it.id == id) it.copy(isTrash = false, deletedAt = null) else it
        }
        persistAsync()
        touch()
    }

    fun deleteForever(id: String) {
        entries = entries.filter { it.id != id }
        persistAsync()
        touch()
    }

    fun purgeTrash() {
        entries = entries.filter { !it.isTrash }
        persistAsync()
        touch()
    }

    fun addCustomCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        if (customCategories.any { it.equals(trimmed, ignoreCase = true) }) return
        customCategories = customCategories + trimmed
        persistAsync()
        touch()
    }

    fun navigateToEntry(entryId: String) {
        pendingVaultEntryId = entryId
        activeTab = MainTab.VAULT
        touch()
    }

    // ---- Clipboard Hygiene ----

    fun copySecret(text: String, isSensitive: Boolean = true): Boolean {
        val ok = services.clipboard.copy(text, isSensitive)
        lastCopyFailed = !ok
        if (!ok) return false

        lastCopied = text
        clipboardJob?.cancel()
        val seconds = settings.clipboardClearSeconds
        if (seconds > 0) {
            clipboardCountdown = seconds
            clipboardJob = scope.launch {
                for (remaining in seconds downTo 1) {
                    clipboardCountdown = remaining
                    delay(1_000L)
                }
                clipboardCountdown = 0
                clearClipboardIfOurs()
            }
        } else {
            clipboardCountdown = 0
        }
        touch()
        return true
    }

    fun clearClipboardIfOurs() {
        clipboardJob?.cancel()
        clipboardJob = null
        clipboardCountdown = 0
        val ours = lastCopied ?: return
        lastCopied = null
        // Fail-safe: on Android 10+ when backgrounded, currentText() returns null.
        // Clear when unreadable OR when it still holds our copied secret.
        val current = services.clipboard.currentText()
        if (current == null || current == ours) {
            services.clipboard.clear()
        }
    }

    // ---- Local Encrypted Export / Import (SAF) ----

    suspend fun exportBackupToFile(): Boolean {
        val keySnapshot = sessionKey?.copyOf() ?: return false
        val saltSnapshot = sessionSalt ?: run {
            VaultCrypto.wipe(keySnapshot)
            return false
        }
        return try {
            val nowIso = clockNowInstant().toString()
            val payload = VaultPayload(entries, customCategories, nowIso)
            val json = withContext(computeDispatcher) {
                val envelope = services.cipher.encryptPayloadWithKey(
                    payload, keySnapshot, saltSnapshot, sessionIterations,
                )
                services.cipher.envelopeToJson(envelope)
            }
            val fileName = DriveBackupService.backupFileName(nowIso)
            suppressAutoLock(180)
            val saved = services.fileExchange.saveTextFile(fileName, json)
            if (saved) {
                lastBackupTime = nowIso
                persistSuspend()
            }
            saved
        } finally {
            clearAutoLockSuppression()
            VaultCrypto.wipe(keySnapshot)
        }
    }

    suspend fun exportRawCorruptVault(): Boolean {
        val raw = withContext(ioDispatcher) { services.vaultStore.readRaw() } ?: return false
        val dateStamp = clockNowInstant().toString().take(10)
        return services.fileExchange.saveTextFile("isecure-unreadable-vault-$dateStamp.json", raw)
    }

    suspend fun pickBackupFile(): String? {
        suppressAutoLock(180)
        return try {
            services.fileExchange.openTextFile()
        } finally {
            clearAutoLockSuppression()
        }
    }

    suspend fun importBackupJson(jsonText: String, backupSecret: String): Boolean {
        val envelope = services.cipher.parseEnvelope(jsonText) ?: return false
        val incoming = try {
            withContext(computeDispatcher) {
                services.cipher.decryptEnvelope(envelope, backupSecret)
            }
        } catch (_: Exception) {
            return false
        }
        val (mergedEntries, mergedCategories) = VaultLogic.mergePayloads(
            existingEntries = entries,
            existingCategories = customCategories,
            incoming = incoming,
            now = clockNowInstant(),
        )
        entries = mergedEntries
        customCategories = mergedCategories
        persistSuspend()
        touch()
        return true
    }

    // ---- Google Drive Backup ----

    private fun handleDriveException(e: Exception) {
        if (e is DriveAuthExpiredException) {
            driveToken = null
            driveUser = null
            driveBackups = emptyList()
        }
        driveError = e.message ?: "Google Drive request failed."
    }

    suspend fun signInToDrive(): Boolean {
        suppressAutoLock(180)
        driveBusy = true
        driveError = null
        return try {
            val token = withTimeoutOrNull(90_000L) {
                services.driveAuth.authorize()
            } ?: throw Exception("Google sign-in timed out. Please try again.")
            driveToken = token
            driveUser = driveService.fetchProfile(token)
            driveBackups = driveService.listBackups(token)
            true
        } catch (e: Exception) {
            handleDriveException(e)
            false
        } finally {
            clearAutoLockSuppression()
            driveBusy = false
        }
    }

    suspend fun signOutFromDrive() {
        val token = driveToken
        driveToken = null
        driveUser = null
        driveBackups = emptyList()
        driveError = null
        if (token != null) driveService.revoke(token)
    }

    suspend fun refreshDriveBackups() {
        val token = driveToken ?: return
        driveBusy = true
        driveError = null
        try {
            driveBackups = driveService.listBackups(token)
        } catch (e: Exception) {
            handleDriveException(e)
        } finally {
            driveBusy = false
        }
    }

    suspend fun backupToDrive(
        existingFileId: String? = null,
        existingFileName: String? = null,
    ): Boolean {
        val token = driveToken ?: return false
        val keySnapshot = sessionKey?.copyOf() ?: return false
        val saltSnapshot = sessionSalt ?: run {
            VaultCrypto.wipe(keySnapshot)
            return false
        }
        driveBusy = true
        driveError = null
        return try {
            val nowIso = clockNowInstant().toString()
            val payload = VaultPayload(entries, customCategories, nowIso)
            val json = withContext(computeDispatcher) {
                val envelope = services.cipher.encryptPayloadWithKey(
                    payload, keySnapshot, saltSnapshot, sessionIterations,
                )
                services.cipher.envelopeToJson(envelope)
            }
            driveService.uploadBackup(
                token = token,
                envelopeJson = json,
                existingFileId = existingFileId,
                existingFileName = existingFileName,
                nowIso = nowIso,
            )
            lastBackupTime = nowIso
            persistSuspend()
            driveBackups = driveService.listBackups(token)
            true
        } catch (e: Exception) {
            handleDriveException(e)
            false
        } finally {
            VaultCrypto.wipe(keySnapshot)
            driveBusy = false
        }
    }

    suspend fun downloadDriveBackup(file: DriveBackupFile): String? {
        val token = driveToken ?: return null
        driveBusy = true
        driveError = null
        return try {
            driveService.downloadBackup(token, file.id)
        } catch (e: Exception) {
            handleDriveException(e)
            null
        } finally {
            driveBusy = false
        }
    }

    suspend fun deleteDriveBackup(file: DriveBackupFile): Boolean {
        val token = driveToken ?: return false
        driveBusy = true
        driveError = null
        return try {
            driveService.deleteBackup(token, file.id)
            driveBackups = driveService.listBackups(token)
            true
        } catch (e: Exception) {
            handleDriveException(e)
            false
        } finally {
            driveBusy = false
        }
    }

    fun clearDriveError() {
        driveError = null
    }

    // ---- In-app Updater ----

    suspend fun checkForUpdate(silent: Boolean = false) {
        if (updateState is UpdateUiState.Checking || updateState is UpdateUiState.Downloading) return
        if (!silent) {
            updateState = UpdateUiState.Checking
        }
        when (val res = services.updater.checkForUpdate()) {
            is UpdateCheckResult.Available -> {
                updateState = UpdateUiState.Available(res.info)
                updateBannerDismissed = false
            }
            UpdateCheckResult.UpToDate -> {
                if (!silent) updateState = UpdateUiState.UpToDate
            }
            is UpdateCheckResult.Failed -> {
                if (!silent) updateState = UpdateUiState.Error(res.message ?: strings.updateFailedMsg)
            }
        }
    }

    suspend fun downloadUpdate(info: UpdateInfo) {
        updateState = UpdateUiState.Downloading(info, 0)
        try {
            val path = services.updater.downloadAndVerify(info) { pct ->
                updateState = UpdateUiState.Downloading(info, pct)
            }
            updateState = UpdateUiState.Ready(info, path)
        } catch (e: Exception) {
            updateState = UpdateUiState.Error(e.message ?: strings.updateFailedMsg)
        }
    }

    fun installUpdate(info: UpdateInfo, path: String) {
        suppressAutoLock(180)
        when (val result = services.updater.install(path)) {
            InstallResult.STARTED -> { /* Android package installer launched */ }
            InstallResult.NEEDS_PERMISSION -> {
                updateState = UpdateUiState.NeedsPermission(info, path)
            }
        }
    }
}
