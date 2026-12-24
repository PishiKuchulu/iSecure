package com.isecure.app.core.drive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant

class DriveAuthExpiredException : Exception("DRIVE_AUTH_EXPIRED")

class DriveRequestException(message: String) : Exception(message)

data class DriveUserProfile(val email: String?, val displayName: String?)

data class DriveBackupFile(
    val id: String,
    val name: String,
    val size: String? = null,
    val modifiedTime: String? = null,
)

/**
 * Zero-knowledge Google Drive REST layer matching v2.0.8 byte-for-byte
 * (`pishisecure-backup-YYYY-MM-DDTHH-MM-SS.pishivault.json`).
 * Supports create (POST) and overwrite (PATCH) multipart uploads.
 */
class DriveBackupService(private val transport: HttpTransport) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val BACKUP_FILE_PREFIX = "pishisecure-backup-"
        const val BACKUP_FILE_EXT = ".pishivault.json"
        private const val LIST_QUERY = "trashed = false and name contains 'pishisecure-backup'"

        fun backupFileName(nowIso: String): String {
            val stamp = nowIso.replace(":", "-").replace(".", "-").take(19)
            return "$BACKUP_FILE_PREFIX$stamp$BACKUP_FILE_EXT"
        }
    }

    private fun encode(value: String): String {
        val sb = StringBuilder(value.length * 2)
        for (byte in value.encodeToByteArray()) {
            val v = byte.toInt() and 0xFF
            val c = v.toChar()
            val unreserved = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' ||
                c == '-' || c == '.' || c == '_' || c == '~'
            if (unreserved) {
                sb.append(c)
            } else {
                sb.append('%')
                sb.append("0123456789ABCDEF"[v ushr 4])
                sb.append("0123456789ABCDEF"[v and 0x0F])
            }
        }
        return sb.toString()
    }

    private fun bearer(token: String) = mapOf("Authorization" to "Bearer $token")

    private fun ensureOk(status: Int, body: String) {
        if (status == 401) throw DriveAuthExpiredException()
        if (status !in 200..299) {
            val detail = try {
                json.parseToJsonElement(body).jsonObject["error"]
                    ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            } catch (_: Exception) {
                null
            }
            throw DriveRequestException(detail ?: "Google Drive request failed ($status)")
        }
    }

    /** Cosmetic profile lookup capped at 10s so it never stalls sign-in. */
    suspend fun fetchProfile(token: String): DriveUserProfile = try {
        val res = transport.request(
            method = "GET",
            url = "https://www.googleapis.com/oauth2/v3/userinfo",
            headers = bearer(token),
            timeoutMs = 10_000,
        )
        if (res.status !in 200..299) {
            DriveUserProfile(null, null)
        } else {
            val root = json.parseToJsonElement(res.body).jsonObject
            DriveUserProfile(
                email = root["email"]?.jsonPrimitive?.contentOrNull,
                displayName = root["name"]?.jsonPrimitive?.contentOrNull,
            )
        }
    } catch (_: Exception) {
        DriveUserProfile(null, null)
    }

    suspend fun revoke(token: String) {
        try {
            transport.request(
                method = "POST",
                url = "https://oauth2.googleapis.com/revoke",
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
                body = "token=${encode(token)}".encodeToByteArray(),
                timeoutMs = 10_000,
            )
        } catch (_: Exception) {
            // Best effort only; caller already dropped the in-memory token.
        }
    }

    suspend fun listBackups(token: String): List<DriveBackupFile> {
        val fields = encode("files(id,name,size,modifiedTime)")
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${encode(LIST_QUERY)}&orderBy=modifiedTime%20desc&fields=$fields&spaces=drive"
        val res = transport.request("GET", url, bearer(token))
        ensureOk(res.status, res.body)
        val files = try {
            json.parseToJsonElement(res.body).jsonObject["files"]?.jsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        return files.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            DriveBackupFile(
                id = id,
                name = name,
                size = obj["size"]?.jsonPrimitive?.contentOrNull,
                modifiedTime = obj["modifiedTime"]?.jsonPrimitive?.contentOrNull,
            )
        }
    }

    suspend fun uploadBackup(
        token: String,
        envelopeJson: String,
        existingFileId: String? = null,
        existingFileName: String? = null,
        nowIso: String = Instant.now().toString(),
    ): DriveBackupFile {
        val fileName = existingFileName ?: backupFileName(nowIso)
        val metadata = buildJsonObject {
            put("name", fileName)
            put("mimeType", "application/json")
            put("description", "iSecure AES-256-GCM Zero-Knowledge Encrypted Vault Backup")
        }
        val boundary = "pishisecure_boundary_${System.currentTimeMillis().toString(36)}"
        val body = "--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            "$metadata\r\n" +
            "--$boundary\r\n" +
            "Content-Type: application/json\r\n\r\n" +
            "$envelopeJson\r\n" +
            "--$boundary--"

        val isUpdate = existingFileId != null
        val endpoint = if (isUpdate) {
            "https://www.googleapis.com/upload/drive/v3/files/${encode(existingFileId)}" +
                "?uploadType=multipart&fields=id,name,size,modifiedTime"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files" +
                "?uploadType=multipart&fields=id,name,size,modifiedTime"
        }
        val res = transport.request(
            method = if (isUpdate) "PATCH" else "POST",
            url = endpoint,
            headers = bearer(token) + mapOf("Content-Type" to "multipart/related; boundary=$boundary"),
            body = body.encodeToByteArray(),
        )
        ensureOk(res.status, res.body)
        val root = json.parseToJsonElement(res.body).jsonObject
        return DriveBackupFile(
            id = root["id"]?.jsonPrimitive?.contentOrNull ?: "",
            name = root["name"]?.jsonPrimitive?.contentOrNull ?: fileName,
            size = root["size"]?.jsonPrimitive?.contentOrNull,
            modifiedTime = root["modifiedTime"]?.jsonPrimitive?.contentOrNull,
        )
    }

    suspend fun downloadBackup(token: String, fileId: String): String {
        val url = "https://www.googleapis.com/drive/v3/files/${encode(fileId)}?alt=media"
        val res = transport.request("GET", url, bearer(token))
        ensureOk(res.status, res.body)
        return res.body
    }

    suspend fun deleteBackup(token: String, fileId: String) {
        val url = "https://www.googleapis.com/drive/v3/files/${encode(fileId)}"
        val res = transport.request("DELETE", url, bearer(token))
        ensureOk(res.status, res.body)
    }
}
