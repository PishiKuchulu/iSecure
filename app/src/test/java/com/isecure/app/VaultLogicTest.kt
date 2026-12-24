package com.isecure.app

import com.isecure.app.core.crypto.JvmVaultCipher
import com.isecure.app.core.logic.PasswordGenerator
import com.isecure.app.core.logic.RandomSource
import com.isecure.app.core.logic.VaultLogic
import com.isecure.app.core.model.VaultEntry
import com.isecure.app.core.model.VaultPayload
import org.junit.Test
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class DeterministicRandom(seed: Long) : RandomSource {
    private var state = seed
    override fun nextBytes(count: Int): ByteArray {
        val out = ByteArray(count)
        for (i in 0 until count) {
            state = state * 6364136223846793005L + 1442695040888963407L
            out[i] = (state ushr 33).toByte()
        }
        return out
    }
}

class VaultLogicTest {
    private fun entry(
        id: String,
        password: String?,
        modified: String = "2026-11-17T00:00:00Z",
        type: String = "website",
        trash: Boolean = false,
        deletedAt: String? = null,
    ) = VaultEntry(
        id = id,
        title = id,
        username = "user@example.com",
        password = password,
        category = "Personal",
        isTrash = trash,
        deletedAt = deletedAt,
        createdDate = "2026-01-01T00:00:00Z",
        modifiedDate = modified,
        entryType = type,
    )

    @Test
    fun entropyMatchesTypeScriptReferenceValues() {
        assertEquals(0, VaultLogic.calculateEntropy(""))
        assertEquals(34, VaultLogic.calculateEntropy("password"))
        assertEquals(67, VaultLogic.calculateEntropy("Tr0ub4dor&3"))
        assertEquals(50, VaultLogic.calculateEntropy("رمزعبور123"))
        assertEquals(22, VaultLogic.calculateEntropy("aaaaaaaaaaaaaaaa"))
        assertEquals(131, VaultLogic.calculateEntropy("Xk9#mQ2\$vL8&nR4!pZw7"))
    }

    @Test
    fun auditDetectsWeakReusedOldAndHandlesPrototypeNames() {
        val now = Instant.parse("2026-11-17T00:00:00Z")
        val entries = listOf(
            entry("weak", "password"),
            entry("reuse-a", "__proto__"),
            entry("reuse-b", "__proto__"),
            entry("old", "Xk9#mQ2\$vL8&nR4!pZw7", modified = "2026-01-01T00:00:00Z"),
            entry("note", "password", type = "note"),
            entry("trashed", "password", trash = true, deletedAt = "2026-11-01T00:00:00Z"),
        )
        val result = VaultLogic.auditVault(entries, now)
        assertEquals(listOf("weak", "reuse-a", "reuse-b"), result.weakIds)
        assertEquals(setOf("reuse-a", "reuse-b"), result.reusedIds.toSet())
        assertEquals(listOf("old"), result.oldIds)
        assertEquals(15, result.score)
    }

    @Test
    fun mergePayloadsComparesInstantsAndDedupsCategories() {
        val now = Instant.parse("2026-12-01T00:00:00Z")
        val existing = listOf(
            entry("a", "old", modified = "2026-11-01T10:00:00+02:00"),
            entry("b", "keep", modified = "2026-11-20T00:00:00Z"),
        )
        val incoming = VaultPayload(
            entries = listOf(
                entry("a", "new", modified = "2026-11-01T09:00:00Z"),
                entry("b", "stale", modified = "2026-11-10T00:00:00Z"),
                entry("expired", "x", trash = true, deletedAt = "2026-10-01T00:00:00Z"),
            ),
            customCategories = listOf("personal", "Travel"),
        )
        val (mergedEntries, mergedCats) = VaultLogic.mergePayloads(
            existingEntries = existing,
            existingCategories = listOf("Personal"),
            incoming = incoming,
            now = now,
        )
        assertEquals(2, mergedEntries.size)
        assertEquals("new", mergedEntries.first { it.id == "a" }.password)
        assertEquals("keep", mergedEntries.first { it.id == "b" }.password)
        assertEquals(listOf("Personal", "Travel"), mergedCats)
    }

    @Test
    fun generatorEnforcesOptionsAndEmptyPool() {
        val random = DeterministicRandom(42)
        val pwd = PasswordGenerator.generate(random, PasswordGenerator.Options(length = 32, excludeSimilar = true))
        assertNotNull(pwd)
        assertEquals(32, pwd.length)
        assertFalse(pwd.any { it in "loIO01|.," })
        assertTrue(pwd.any { it in 'a'..'z' })
        assertTrue(pwd.any { it in 'A'..'Z' })
        assertTrue(pwd.any { it in '0'..'9' })
        assertNull(
            PasswordGenerator.generate(
                random,
                PasswordGenerator.Options(includeLower = false, includeUpper = false, includeNumbers = false, includeSymbols = false),
            ),
        )
    }

    @Test
    fun safeExternalUrlBlocksDangerousSchemes() {
        assertEquals("https://example.com/login", VaultLogic.safeExternalUrl("https://example.com/login"))
        assertNull(VaultLogic.safeExternalUrl("javascript:alert(1)"))
        assertNull(VaultLogic.safeExternalUrl("data:text/html,hi"))
        assertNull(VaultLogic.safeExternalUrl("not-a-url"))
    }

    @Test
    fun sparsePayloadDeserializesSafely() {
        val sparse = """{"entries":[{"id":"e1","title":"Sparse"}]}"""
        val payload = JvmVaultCipher.json.decodeFromString(VaultPayload.serializer(), sparse)
        assertEquals(1, payload.entries.size)
        assertEquals("e1", payload.entries[0].id)
        assertEquals("Personal", payload.entries[0].category)
        assertEquals("website", payload.entries[0].entryType)
    }
}
