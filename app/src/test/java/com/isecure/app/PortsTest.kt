package com.isecure.app

import com.isecure.app.core.drive.DriveAuthExpiredException
import com.isecure.app.core.drive.DriveBackupService
import com.isecure.app.core.drive.HttpResponse
import com.isecure.app.core.drive.HttpTransport
import com.isecure.app.core.update.UpdateFeed
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeHttpTransport(
    val responder: (method: String, url: String, body: ByteArray?) -> HttpResponse,
) : HttpTransport {
    data class RecordedCall(val method: String, val url: String, val body: String?)
    val calls = mutableListOf<RecordedCall>()

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        timeoutMs: Int,
    ): HttpResponse {
        calls.add(RecordedCall(method, url, body?.decodeToString()))
        return responder(method, url, body)
    }
}

class PortsTest {
    private val validManifest = """
        {"version":"3.1.0","tag":"v3.1.0","apkName":"iSecure-3.1.0-release.apk",
         "downloadUrl":"https://isecure-update.farzad-sholeh.workers.dev/dl/iSecure-3.1.0-release.apk",
         "sha256":"${"A".repeat(64)}","sizeBytes":7343347}
    """.trimIndent()

    @Test
    fun updateFeedNormalizesSha256AndValidatesStrictly() {
        val info = UpdateFeed.availableUpdate(validManifest, "3.0.0")
        assertNotNull(info)
        assertEquals("a".repeat(64), info.sha256)
        assertNull(UpdateFeed.availableUpdate(validManifest, "3.1.0"))
        assertNull(UpdateFeed.parseManifest(validManifest.replace("7343347", "0")))
        assertNull(UpdateFeed.parseManifest(validManifest.replace("iSecure-3.1.0-release.apk", "../bad.apk")))
        assertNull(UpdateFeed.parseManifest(validManifest.replace("isecure-update.farzad-sholeh.workers.dev", "evil.example")))
        assertNull(UpdateFeed.parseManifest(validManifest.replace("3.1.0", "3.1")))
    }

    @Test
    fun driveBackupServiceHandlesListUploadOverwriteAnd401() = runTest {
        assertEquals(
            "pishisecure-backup-2026-12-24T12-30-00.pishivault.json",
            DriveBackupService.backupFileName("2026-12-24T12:30:00.123Z"),
        )

        val transport = FakeHttpTransport { method, url, _ ->
            when {
                url.contains("drive/v3/files?") && method == "GET" ->
                    HttpResponse(200, """{"files":[{"id":"id1","name":"pishisecure-backup-1.pishivault.json","size":"512"}]}""")
                method == "POST" ->
                    HttpResponse(200, """{"id":"created","name":"pishisecure-backup-new.pishivault.json"}""")
                method == "PATCH" ->
                    HttpResponse(200, """{"id":"id1","name":"pishisecure-backup-1.pishivault.json"}""")
                else -> HttpResponse(401, "{}")
            }
        }
        val service = DriveBackupService(transport)
        assertEquals(1, service.listBackups("tok").size)
        assertEquals("created", service.uploadBackup("tok", "{\"version\":2}").id)
        assertEquals("id1", service.uploadBackup("tok", "{\"version\":2}", existingFileId = "id1", existingFileName = "pishisecure-backup-1.pishivault.json").id)
        assertTrue(transport.calls.any { it.method == "PATCH" && it.url.contains("id1") })
        assertFailsWith<DriveAuthExpiredException> {
            service.downloadBackup("tok", "id1")
        }
    }
}
