package com.isecure.app.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.isecure.app.core.drive.HttpTransport
import com.isecure.app.core.drive.JvmHttpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

enum class InstallResult { STARTED, NEEDS_PERMISSION }

sealed interface UpdateCheckResult {
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val message: String?) : UpdateCheckResult
}

interface UpdateService {
    fun currentVersion(): String
    suspend fun checkForUpdate(): UpdateCheckResult
    suspend fun downloadAndVerify(info: UpdateInfo, onProgress: (Int) -> Unit): String
    fun install(path: String): InstallResult
}

/**
 * Honest fail-closed in-app updater:
 * 1. Fetches and strictly validates the feed manifest (never reports false "up to date").
 * 2. Downloads APK with manual HTTPS-only redirects (max 5 hops) and a hard 4x byte cap.
 * 3. Computes streaming SHA-256 while downloading (zero giant Base64 bridge allocations).
 * 4. Verifies exact declared byte length, SHA-256 digest, and same-signer certificate.
 * 5. Hands the verified APK to Android's package installer via tightly-scoped FileProvider.
 */
class AndroidAppUpdater(
    private val context: Context,
    private val transport: HttpTransport = JvmHttpTransport(),
) : UpdateService {
    override fun currentVersion(): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    } catch (_: Exception) {
        "0.0.0"
    }

    override suspend fun checkForUpdate(): UpdateCheckResult {
        val res = try {
            transport.request("GET", UpdateFeed.MANIFEST_URL)
        } catch (e: Exception) {
            return UpdateCheckResult.Failed(e.message)
        }
        if (res.status !in 200..299) {
            return UpdateCheckResult.Failed("Update feed returned HTTP ${res.status}")
        }
        if (UpdateFeed.parseManifest(res.body) == null) {
            return UpdateCheckResult.Failed("Update feed manifest was invalid")
        }
        val available = UpdateFeed.availableUpdate(res.body, currentVersion())
        return if (available != null) {
            UpdateCheckResult.Available(available)
        } else {
            UpdateCheckResult.UpToDate
        }
    }

    override suspend fun downloadAndVerify(
        info: UpdateInfo,
        onProgress: (Int) -> Unit,
    ): String = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, info.fileName)
        if (!target.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            throw IOException("Invalid update file path.")
        }

        val capBytes = info.sizeBytes.coerceAtMost(UpdateFeed.MAX_SIZE_BYTES) * 4
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        var currentUrl = info.downloadUrl
        var connection: HttpURLConnection? = null

        try {
            var opened = false
            for (hop in 0..MAX_REDIRECTS) {
                val uri = URI(currentUrl)
                if (!uri.scheme.equals("https", ignoreCase = true)) {
                    throw IOException("Refusing non-HTTPS update URL.")
                }
                connection = (uri.toURL().openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 30_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "iSecure-Android-Updater")
                }
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirect missing Location header.")
                    val resolved = uri.resolve(location).toString()
                    connection.disconnect()
                    connection = null
                    currentUrl = resolved
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("Download failed (HTTP $code)")
                }
                opened = true
                break
            }
            if (!opened || connection == null) {
                throw IOException("Too many redirects while downloading update.")
            }

            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastPct = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > capBytes) {
                            throw IOException("Download exceeded the maximum size cap.")
                        }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        if (info.sizeBytes > 0) {
                            val pct = (total * 100 / info.sizeBytes).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                withContext(Dispatchers.Main) { onProgress(pct) }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            connection?.disconnect()
        }

        if (total != info.sizeBytes) {
            target.delete()
            throw IOException("Downloaded size does not match the manifest.")
        }
        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actualSha.equals(info.sha256, ignoreCase = true)) {
            target.delete()
            throw IOException("SHA-256 checksum mismatch — download discarded.")
        }
        if (!signerMatches(target)) {
            target.delete()
            throw IOException("Update certificate does not match the installed app.")
        }
        target.absolutePath
    }

    private fun signaturesOf(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: emptyArray()
        } else {
            @Suppress("DEPRECATION")
            info.signatures ?: emptyArray()
        }
        return signatures.map { sig ->
            MessageDigest.getInstance("SHA-256")
                .digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun signerMatches(apk: File): Boolean {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archive = context.packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
        val installed = try {
            context.packageManager.getPackageInfo(context.packageName, flags)
        } catch (_: Exception) {
            null
        }
        val archiveSigners = signaturesOf(archive)
        val installedSigners = signaturesOf(installed)
        return archiveSigners.isNotEmpty() &&
            installedSigners.isNotEmpty() &&
            archiveSigners == installedSigners
    }

    override fun install(path: String): InstallResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return InstallResult.NEEDS_PERMISSION
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(path),
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return InstallResult.STARTED
    }

    companion object {
        private const val MAX_REDIRECTS = 5
    }
}
