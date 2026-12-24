package com.isecure.app

import com.isecure.app.core.crypto.JvmVaultCipher
import com.isecure.app.core.drive.DriveAuthProvider
import com.isecure.app.core.drive.HttpResponse
import com.isecure.app.core.drive.HttpTransport
import com.isecure.app.core.files.FileExchange
import com.isecure.app.core.logic.RandomSource
import com.isecure.app.core.model.UserSettings
import com.isecure.app.core.model.VaultEntry
import com.isecure.app.core.security.BiometricRetrieveResult
import com.isecure.app.core.security.BiometricService
import com.isecure.app.core.security.BiometricStoreResult
import com.isecure.app.core.security.ClipboardService
import com.isecure.app.core.storage.SettingsStore
import com.isecure.app.core.storage.VaultLoadResult
import com.isecure.app.core.storage.VaultStore
import com.isecure.app.core.update.InstallResult
import com.isecure.app.core.update.UpdateCheckResult
import com.isecure.app.core.update.UpdateInfo
import com.isecure.app.core.update.UpdateService
import com.isecure.app.state.AppServices
import com.isecure.app.state.ChangePasswordResult
import com.isecure.app.state.VaultScreen
import com.isecure.app.state.VaultState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class InMemoryVaultStore : VaultStore {
    var raw: String? = null
    var failNextSave = false
    override fun load(): VaultLoadResult {
        val current = raw ?: return VaultLoadResult.Empty
        val parsed = JvmVaultCipher.parseEnvelope(current)
        return if (parsed != null) VaultLoadResult.Ok(parsed) else VaultLoadResult.Corrupt
    }
    override fun save(rawJson: String) {
        if (failNextSave) {
            failNextSave = false
            throw IOException("Disk full")
        }
        raw = rawJson
    }
    override fun readRaw(): String? = raw
    override fun delete() { raw = null }
}

private class InMemorySettingsStore : SettingsStore {
    private var settings = UserSettings()
    private val bools = mutableMapOf<String, Boolean>()
    override fun loadSettings(): UserSettings = settings
    override fun saveSettings(settings: UserSettings) { this.settings = settings }
    override fun getBoolean(key: String, default: Boolean): Boolean = bools[key] ?: default
    override fun putBoolean(key: String, value: Boolean) { bools[key] = value }
    override fun remove(key: String) { bools.remove(key) }
}

private class FakeClipboard : ClipboardService {
    var text: String? = null
    var returnNullOnRead = false
    override fun copy(text: String, isSensitive: Boolean): Boolean { this.text = text; return true }
    override fun currentText(): String? = if (returnNullOnRead) null else text
    override fun clear() { text = null }
}

private class FakeBiometric : BiometricService {
    var available = true
    var stored: String? = null
    var clearedCount = 0
    override fun isAvailable(): Boolean = available
    override fun hasStoredSecret(): Boolean = stored != null
    override fun clearSecret() { stored = null; clearedCount++ }
    override suspend fun storeSecret(secret: String, title: String, subtitle: String, cancelLabel: String): BiometricStoreResult {
        stored = secret
        return BiometricStoreResult.Success
    }
    override suspend fun retrieveSecret(title: String, subtitle: String, cancelLabel: String): BiometricRetrieveResult =
        stored?.let { BiometricRetrieveResult.Success(it) } ?: BiometricRetrieveResult.Error("none")
}

private class FakeAppServices(
    override val vaultStore: InMemoryVaultStore = InMemoryVaultStore(),
    override val settingsStore: InMemorySettingsStore = InMemorySettingsStore(),
    override val clipboard: FakeClipboard = FakeClipboard(),
    override val biometric: FakeBiometric = FakeBiometric(),
) : AppServices {
    override val cipher = JvmVaultCipher
    override val random = object : RandomSource {
        private var s = 12345L
        override fun nextBytes(count: Int) = ByteArray(count) { i ->
            s = s * 1103515245L + 12345L
            ((s ushr 16) + i).toByte()
        }
    }
    override val fileExchange = object : FileExchange {
        override suspend fun saveTextFile(suggestedName: String, content: String) = true
        override suspend fun openTextFile(): String? = null
    }
    override val httpTransport = object : HttpTransport {
        override suspend fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, timeoutMs: Int) =
            HttpResponse(200, "{}")
    }
    override val driveAuth = object : DriveAuthProvider {
        override suspend fun authorize() = "fake-token"
    }
    override val updater = object : UpdateService {
        override fun currentVersion() = "3.0.0"
        override suspend fun checkForUpdate() = UpdateCheckResult.UpToDate
        override suspend fun downloadAndVerify(info: UpdateInfo, onProgress: (Int) -> Unit) = ""
        override fun install(path: String) = InstallResult.STARTED
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class VaultStateTest {
    @Test
    fun setupEnforcesMinLengthAndChangeMasterPasswordRekeysAndClearsBiometric() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val services = FakeAppServices()
        var nowMs = 1_000_000L
        val state = VaultState(
            services = services,
            scope = this,
            computeDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clockNowMs = { nowMs },
            clockNowInstant = { Instant.ofEpochMilli(nowMs) },
            kdfIterations = 1_000,
        )
        state.initialize()
        assertEquals(VaultScreen.SETUP, state.screen)

        // Short password rejected
        assertNotNull(state.setupVault("short", "short"))
        assertEquals(VaultScreen.SETUP, state.screen)

        // Valid setup succeeds
        val oldSecret = "Initial-Strong-Secret!1"
        val newSecret = "Rotated-Strong-Secret!2"
        assertNull(state.setupVault(oldSecret, oldSecret))
        assertEquals(VaultScreen.MAIN, state.screen)

        // Add entry and edit password -> history recorded
        state.addEntry(VaultEntry(title = "Bank", username = "me", password = "pw1"))
        advanceUntilIdle()
        val id = state.entries.single().id
        state.editEntry(id, state.entries.single().copy(password = "pw2"))
        advanceUntilIdle()
        assertEquals(1, state.entries.single().history.size)

        // Enable biometric
        assertNull(state.enableBiometric(oldSecret))
        assertTrue(state.biometricEnabled)

        // Change master password -> biometric cleared, old secret fails, new secret opens vault
        val changed = state.changeMasterPassword(oldSecret, newSecret, newSecret)
        assertEquals(ChangePasswordResult.SUCCESS_BIO_RESET, changed)
        assertFalse(state.biometricEnabled)
        assertNull(services.biometric.stored)

        state.lock()
        assertEquals(VaultScreen.UNLOCK, state.screen)
        assertFalse(state.unlock(oldSecret))
        assertTrue(state.unlock(newSecret))
        assertEquals("pw2", state.entries.single().password)
    }

    @Test
    fun backgroundLockHonorsSuppressionAndSaveErrorSurfacesBanner() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val services = FakeAppServices()
        var nowMs = 1_000_000L
        val state = VaultState(
            services = services,
            scope = this,
            computeDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            clockNowMs = { nowMs },
            clockNowInstant = { Instant.ofEpochMilli(nowMs) },
            kdfIterations = 1_000,
        )
        state.initialize()
        assertNull(state.setupVault("Strong-Master-Pass!123", "Strong-Master-Pass!123"))

        // Suppressed background event does NOT lock
        state.suppressAutoLock(180)
        state.onAppBackgrounded()
        assertEquals(VaultScreen.MAIN, state.screen)

        // Unsuppressed background event locks immediately and clears clipboard fail-safely
        state.copySecret("top-secret-pw")
        services.clipboard.returnNullOnRead = true
        state.clearAutoLockSuppression()
        state.onAppBackgrounded()
        assertEquals(VaultScreen.UNLOCK, state.screen)
        assertNull(services.clipboard.text)

        // Save error banner (P-02)
        assertTrue(state.unlock("Strong-Master-Pass!123"))
        services.vaultStore.failNextSave = true
        state.addEntry(VaultEntry(title = "Test", username = "u", password = "p"))
        advanceUntilIdle()
        assertNotNull(state.persistError)
    }

    @Test
    fun bioOfferSecretClearedOnLock() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val services = FakeAppServices()
        val state = VaultState(
            services = services,
            scope = this,
            computeDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            kdfIterations = 1_000,
        )
        state.initialize()
        assertNull(state.setupVault("Strong-Master-Pass!123", "Strong-Master-Pass!123"))
        state.lock()
        assertTrue(state.unlock("Strong-Master-Pass!123", fromPasswordForm = true))
        assertNotNull(state.bioOfferSecret)
        state.lock()
        assertNull(state.bioOfferSecret)
    }
}
