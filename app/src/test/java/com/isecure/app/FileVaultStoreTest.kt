package com.isecure.app

import com.isecure.app.core.crypto.JvmVaultCipher
import com.isecure.app.core.model.VaultPayload
import com.isecure.app.core.storage.FileVaultStore
import com.isecure.app.core.storage.VaultLoadResult
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FileVaultStoreTest {
    private fun newFixture(): Pair<FileVaultStore, File> {
        val dir = createTempDirectory("isecure-vault-test").toFile()
        dir.deleteOnExit()
        return FileVaultStore(dir, JvmVaultCipher) to dir
    }

    private fun validEnvelopeJson(): String {
        val env = JvmVaultCipher.encryptPayload(VaultPayload(), "test-master-secret!", iterations = 1_000)
        return JvmVaultCipher.envelopeToJson(env)
    }

    private fun vaultFile(dir: File) = File(File(dir, "vault"), "pishisecure_vault_v2.json")
    private fun tmpFile(dir: File) = File(File(dir, "vault"), "pishisecure_vault_v2.json.tmp")

    @Test
    fun emptyDirectoryReportsEmpty() {
        val (store, _) = newFixture()
        assertIs<VaultLoadResult.Empty>(store.load())
    }

    @Test
    fun saveAndOverwriteRoundTripWithoutLeftoverTmp() {
        val (store, dir) = newFixture()
        val first = validEnvelopeJson()
        val second = validEnvelopeJson()

        store.save(first)
        assertIs<VaultLoadResult.Ok>(store.load())
        assertFalse(tmpFile(dir).exists())

        store.save(second)
        assertEquals(second, vaultFile(dir).readText(Charsets.UTF_8))
        assertFalse(tmpFile(dir).exists())
    }

    @Test
    fun missingMainWithValidTmpRecoversAndPromotes() {
        val (store, dir) = newFixture()
        val json = validEnvelopeJson()
        tmpFile(dir).parentFile?.mkdirs()
        tmpFile(dir).writeText(json, Charsets.UTF_8)

        val result = store.load()
        assertIs<VaultLoadResult.Ok>(result)
        assertTrue(vaultFile(dir).exists())
        assertEquals(json, vaultFile(dir).readText(Charsets.UTF_8))
        assertFalse(tmpFile(dir).exists())
    }

    @Test
    fun corruptMainWithValidTmpRecoversTmp() {
        val (store, dir) = newFixture()
        val json = validEnvelopeJson()
        vaultFile(dir).parentFile?.mkdirs()
        vaultFile(dir).writeText("{corrupt", Charsets.UTF_8)
        tmpFile(dir).writeText(json, Charsets.UTF_8)

        assertIs<VaultLoadResult.Ok>(store.load())
        assertEquals(json, vaultFile(dir).readText(Charsets.UTF_8))
    }

    @Test
    fun corruptMainOrInvalidTmpStaysCorruptNeverEmpty() {
        val (store, dir) = newFixture()
        vaultFile(dir).parentFile?.mkdirs()
        vaultFile(dir).writeText("broken", Charsets.UTF_8)
        assertIs<VaultLoadResult.Corrupt>(store.load())

        vaultFile(dir).delete()
        tmpFile(dir).writeText("garbage", Charsets.UTF_8)
        assertIs<VaultLoadResult.Corrupt>(store.load())
    }

    @Test
    fun deleteRemovesBothMainAndTmp() {
        val (store, dir) = newFixture()
        store.save(validEnvelopeJson())
        tmpFile(dir).writeText("staged", Charsets.UTF_8)
        store.delete()
        assertFalse(vaultFile(dir).exists())
        assertFalse(tmpFile(dir).exists())
    }
}
