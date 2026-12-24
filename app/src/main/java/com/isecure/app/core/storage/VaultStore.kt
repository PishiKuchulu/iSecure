package com.isecure.app.core.storage

import com.isecure.app.core.crypto.VaultCipher
import com.isecure.app.core.model.EncryptedVaultEnvelope
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

sealed interface VaultLoadResult {
    data class Ok(val envelope: EncryptedVaultEnvelope) : VaultLoadResult
    data object Empty : VaultLoadResult
    data object Corrupt : VaultLoadResult
}

interface VaultStore {
    fun load(): VaultLoadResult
    fun save(rawJson: String)
    fun readRaw(): String?
    fun delete()
}

/**
 * API-23-safe encrypted vault file store with AUD-015 crash-window recovery.
 *
 * Uses the EXACT relative path (`vault/pishisecure_vault_v2.json` under
 * `context.filesDir`) used by the Capacitor v2.0.8 and KMP editions so an
 * in-place upgrade preserves the user's vault seamlessly.
 *
 * Deliberately avoids `java.nio.file.Files` (API 26+) to prevent
 * `NoClassDefFoundError` on Android 6 & 7 (API 23-25).
 */
class FileVaultStore(
    private val baseDir: File,
    private val cipher: VaultCipher,
) : VaultStore {
    private val vaultDir: File get() = File(baseDir, "vault")
    private val vaultFile: File get() = File(vaultDir, "pishisecure_vault_v2.json")
    private val tmpFile: File get() = File(vaultDir, "pishisecure_vault_v2.json.tmp")

    private sealed interface RawRead {
        data object Absent : RawRead
        data class Present(val text: String) : RawRead
        data object Unreadable : RawRead
    }

    private fun readFileSafe(file: File): RawRead {
        if (!file.exists()) return RawRead.Absent
        return try {
            RawRead.Present(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            RawRead.Unreadable
        }
    }

    private fun classify(raw: String): VaultLoadResult {
        val parsed = cipher.parseEnvelope(raw)
        return if (parsed != null) VaultLoadResult.Ok(parsed) else VaultLoadResult.Corrupt
    }

    private fun replaceWithTmp(): Boolean {
        if (tmpFile.renameTo(vaultFile)) return true
        // Some non-POSIX filesystems (e.g. Windows JVM unit tests) refuse to
        // overwrite an existing target with File.renameTo. Drop target & retry.
        // On crash inside this window, load() recovers from the intact tmpFile.
        if (vaultFile.exists()) {
            vaultFile.delete()
        }
        return tmpFile.renameTo(vaultFile)
    }

    private fun recoverFromTmp(): VaultLoadResult.Ok? {
        val tmpRead = readFileSafe(tmpFile)
        if (tmpRead !is RawRead.Present) return null
        val classified = classify(tmpRead.text)
        if (classified !is VaultLoadResult.Ok) return null
        // Best-effort promotion; even if rename fails, the valid envelope is in hand.
        replaceWithTmp()
        return classified
    }

    override fun load(): VaultLoadResult {
        val mainRead = readFileSafe(vaultFile)
        when (mainRead) {
            is RawRead.Present -> {
                val classified = classify(mainRead.text)
                if (classified is VaultLoadResult.Ok) return classified
                return recoverFromTmp() ?: VaultLoadResult.Corrupt
            }
            RawRead.Unreadable -> {
                return recoverFromTmp() ?: VaultLoadResult.Corrupt
            }
            RawRead.Absent -> {
                val tmpRead = readFileSafe(tmpFile)
                return when (tmpRead) {
                    is RawRead.Present -> recoverFromTmp() ?: VaultLoadResult.Corrupt
                    RawRead.Unreadable -> VaultLoadResult.Corrupt
                    RawRead.Absent -> VaultLoadResult.Empty
                }
            }
        }
    }

    override fun save(rawJson: String) {
        if (!vaultDir.exists() && !vaultDir.mkdirs()) {
            throw IOException("Could not create vault directory.")
        }
        val bytes = rawJson.toByteArray(Charsets.UTF_8)
        // Stage complete payload and fsync before replacing the authoritative file.
        FileOutputStream(tmpFile, false).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
        if (!replaceWithTmp()) {
            throw IOException("Could not atomically replace vault file.")
        }
    }

    override fun readRaw(): String? {
        val mainRead = readFileSafe(vaultFile)
        if (mainRead is RawRead.Present) return mainRead.text
        val tmpRead = readFileSafe(tmpFile)
        if (tmpRead is RawRead.Present) return tmpRead.text
        return null
    }

    override fun delete() {
        if (vaultFile.exists()) vaultFile.delete()
        if (tmpFile.exists()) tmpFile.delete()
    }
}
