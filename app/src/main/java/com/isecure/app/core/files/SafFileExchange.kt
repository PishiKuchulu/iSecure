package com.isecure.app.core.files

import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface FileExchange {
    suspend fun saveTextFile(suggestedName: String, content: String): Boolean
    suspend fun openTextFile(): String?
}

/**
 * Storage Access Framework (SAF) file picker with AUD-022 cancellation safety
 * so cancelled coroutines never wedge future import/export calls.
 */
class SafFileExchange(private val activity: ComponentActivity) : FileExchange {
    @Volatile
    private var pendingContent: String = ""

    @Volatile
    private var saveDeferred: CompletableDeferred<Boolean>? = null

    @Volatile
    private var openDeferred: CompletableDeferred<String?>? = null

    private val saveLauncher = activity.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val deferred = saveDeferred
        saveDeferred = null
        if (deferred == null) return@registerForActivityResult
        if (uri == null) {
            deferred.complete(false)
            return@registerForActivityResult
        }
        val contentToWrite = pendingContent
        pendingContent = ""
        val ok = try {
            activity.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(contentToWrite.encodeToByteArray())
                stream.flush()
            } != null
        } catch (_: Exception) {
            false
        }
        deferred.complete(ok)
    }

    private val openLauncher = activity.registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val deferred = openDeferred
        openDeferred = null
        if (deferred == null) return@registerForActivityResult
        if (uri == null) {
            deferred.complete(null)
            return@registerForActivityResult
        }
        val text = try {
            activity.contentResolver.openInputStream(uri)?.use { stream ->
                stream.readBytes().decodeToString()
            }
        } catch (_: Exception) {
            null
        }
        deferred.complete(text)
    }

    override suspend fun saveTextFile(suggestedName: String, content: String): Boolean {
        if (saveDeferred != null) return false
        pendingContent = content
        val deferred = CompletableDeferred<Boolean>()
        saveDeferred = deferred
        return try {
            withContext(Dispatchers.Main) {
                saveLauncher.launch(suggestedName)
            }
            deferred.await()
        } catch (_: Exception) {
            false
        } finally {
            if (saveDeferred === deferred) {
                saveDeferred = null
                pendingContent = ""
            }
        }
    }

    override suspend fun openTextFile(): String? {
        if (openDeferred != null) return null
        val deferred = CompletableDeferred<String?>()
        openDeferred = deferred
        return try {
            withContext(Dispatchers.Main) {
                openLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
            deferred.await()
        } catch (_: Exception) {
            null
        } finally {
            if (openDeferred === deferred) openDeferred = null
        }
    }
}
