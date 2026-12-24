package com.isecure.app

import com.isecure.app.core.crypto.Base64Codec
import com.isecure.app.core.crypto.JvmVaultCipher
import com.isecure.app.core.crypto.VaultCrypto
import com.isecure.app.core.model.EncryptedVaultEnvelope
import com.isecure.app.core.model.VaultPayload
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CryptoVectorTest {
    private val plainJson = Json { ignoreUnknownKeys = true }

    private fun readResource(name: String): String {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("vectors/$name")) {
            "Missing test vector resource: vectors/$name"
        }
        return stream.use { it.readBytes().decodeToString() }
    }

    @Test
    fun decryptsTypeScriptV2EnvelopeWithPersianSecretAndPayload() {
        val meta = plainJson.parseToJsonElement(readResource("meta.json")).jsonObject
        val secret = meta.getValue("masterSecret").jsonPrimitive.content
        val envelope = JvmVaultCipher.json.decodeFromString(
            EncryptedVaultEnvelope.serializer(),
            readResource("envelope.json"),
        )
        val expected = plainJson.parseToJsonElement(readResource("payload.json"))
        val decrypted = JvmVaultCipher.decryptEnvelope(envelope, secret)
        val actual = JvmVaultCipher.json.encodeToJsonElement(VaultPayload.serializer(), decrypted)
        assertEquals(expected, actual)
    }

    @Test
    fun rejectsWrongPasswordAndTamperedCiphertext() {
        val meta = plainJson.parseToJsonElement(readResource("meta.json")).jsonObject
        val secret = meta.getValue("masterSecret").jsonPrimitive.content
        val envelope = JvmVaultCipher.json.decodeFromString(
            EncryptedVaultEnvelope.serializer(),
            readResource("envelope.json"),
        )

        assertFailsWith<Exception> {
            JvmVaultCipher.decryptEnvelope(envelope, "wrong-master-password")
        }

        val raw = Base64Codec.decode(envelope.ciphertext)
        raw[0] = (raw[0].toInt() xor 0xFF).toByte()
        val tampered = envelope.copy(ciphertext = Base64Codec.encode(raw))
        assertFailsWith<Exception> {
            JvmVaultCipher.decryptEnvelope(tampered, secret)
        }
    }

    @Test
    fun createNewVaultSingleKdfRoundTrips() {
        val payload = JvmVaultCipher.json.decodeFromString(
            VaultPayload.serializer(),
            readResource("payload.json"),
        )
        val (envelope, sessionKey) = JvmVaultCipher.createNewVault(
            payload = payload,
            masterSecret = "رمز-جدید-Test!123",
            iterations = 5_000,
        )
        try {
            assertTrue(envelope.isValid())
            assertEquals(5_000, envelope.iterations)
            val decoded = JvmVaultCipher.decryptEnvelope(envelope, "رمز-جدید-Test!123")
            assertEquals(payload, decoded)
            val reEncrypted = JvmVaultCipher.encryptPayloadWithKey(
                payload = decoded,
                key = sessionKey,
                saltBase64 = envelope.salt,
                iterations = envelope.iterations,
            )
            assertEquals(payload, JvmVaultCipher.decryptEnvelope(reEncrypted, "رمز-جدید-Test!123"))
        } finally {
            VaultCrypto.wipe(sessionKey)
        }
    }

    @Test
    fun envelopeValidatorEnforcesIterationBounds() {
        val base = EncryptedVaultEnvelope(
            version = 2,
            kdf = "PBKDF2-SHA256",
            iterations = 600_000,
            salt = "c2FsdA==",
            iv = "aXY=",
            ciphertext = "Y2lwaGVy",
        )
        assertTrue(base.isValid())
        assertTrue(base.copy(iterations = 10_000_000).isValid())
        assertFalse(base.copy(iterations = 999).isValid())
        assertFalse(base.copy(iterations = 10_000_001).isValid())
        assertFalse(base.copy(version = 1).isValid())
        assertFalse(base.copy(kdf = "SCRYPT").isValid())
    }

    @Test
    fun base64CodecHandlesEmptyPaddingWhitespaceAndInvalid() {
        assertEquals("", Base64Codec.encode(ByteArray(0)))
        assertContentEquals(ByteArray(0), Base64Codec.decode(""))
        val samples = listOf("f", "fo", "foo", "foob", "fooba", "foobar", "سلام دنیا 🔐")
        for (s in samples) {
            val bytes = s.toByteArray(Charsets.UTF_8)
            val encoded = Base64Codec.encode(bytes)
            assertContentEquals(bytes, Base64Codec.decode(encoded))
            assertContentEquals(bytes, Base64Codec.decode(" $encoded\r\n"))
        }
        assertFailsWith<IllegalArgumentException> { Base64Codec.decode("abc") }
        assertFailsWith<IllegalArgumentException> { Base64Codec.decode("ab$=") }
    }
}
