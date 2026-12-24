package com.isecure.app.core.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class UpdateInfo(
    val version: String,
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val publishedAt: String,
)

/**
 * Strict validator for the iSecure Cloudflare Worker update feed.
 * Enforces strict semver, lowercase-normalized 64-hex SHA-256, positive
 * bounded `sizeBytes`, safe `fileName`, and HTTPS feed-origin `/dl/` URL.
 */
object UpdateFeed {
    const val FEED_ORIGIN = "https://isecure-update.farzad-sholeh.workers.dev"
    const val MANIFEST_URL = "$FEED_ORIGIN/update.json"
    const val DOWNLOAD_PREFIX = "$FEED_ORIGIN/dl/"
    const val MAX_SIZE_BYTES = 200L * 1024 * 1024

    private val json = Json { ignoreUnknownKeys = true }
    private val semver = Regex("""^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$""")
    private val sha256Hex = Regex("""^[0-9a-f]{64}$""")
    private val safeFileName = Regex("""^[A-Za-z0-9._-]+$""")

    fun compareVersions(a: String, b: String): Int? {
        val pa = parseSemver(a) ?: return null
        val pb = parseSemver(b) ?: return null
        for (i in 0..2) {
            if (pa[i] != pb[i]) return if (pa[i] < pb[i]) -1 else 1
        }
        return 0
    }

    private fun parseSemver(value: String): List<Int>? {
        val match = semver.matchEntire(value.trim()) ?: return null
        return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
    }

    fun parseManifest(text: String): UpdateInfo? {
        val root: JsonObject = try {
            json.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            return null
        }
        val version = root["version"]?.jsonPrimitive?.contentOrNull ?: return null
        if (parseSemver(version) == null) return null

        val fileName = root["apkName"]?.jsonPrimitive?.contentOrNull
            ?: root["fileName"]?.jsonPrimitive?.contentOrNull ?: return null
        if (fileName.isEmpty() || ".." in fileName || !safeFileName.matches(fileName)) return null

        val downloadUrl = root["downloadUrl"]?.jsonPrimitive?.contentOrNull ?: return null
        if (!downloadUrl.startsWith(DOWNLOAD_PREFIX)) return null

        val sha256 = root["sha256"]?.jsonPrimitive?.contentOrNull?.lowercase() ?: return null
        if (!sha256Hex.matches(sha256)) return null

        val size = root["sizeBytes"]?.jsonPrimitive?.longOrNull ?: return null
        if (size <= 0L || size > MAX_SIZE_BYTES) return null

        val publishedAt = root["publishedAt"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return UpdateInfo(version, fileName, downloadUrl, sha256, size, publishedAt)
    }

    fun availableUpdate(manifestText: String, currentVersion: String): UpdateInfo? {
        val info = parseManifest(manifestText) ?: return null
        val cmp = compareVersions(info.version, currentVersion) ?: return null
        return if (cmp > 0) info else null
    }
}
