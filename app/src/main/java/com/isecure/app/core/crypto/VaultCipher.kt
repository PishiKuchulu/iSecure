package com.isecure.app.core.crypto

import com.isecure.app.core.model.EncryptedVaultEnvelope
import com.isecure.app.core.model.VaultPayload
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

interface VaultCipher {
    /**
     * Derives a fresh key with a random 16-byte salt (single PBKDF2 run)
     * and returns both the encrypted envelope and the derived session key.
     */
    fun createNewVault(
        payload: VaultPayload,
        masterSecret: String,
        iterations: Int = VaultCrypto.DEFAULT_KDF_ITERATIONS,
    ): Pair<EncryptedVaultEnvelope, ByteArray>

    fun encryptPayload(
        payload: VaultPayload,
        masterSecret: String,
        iterations: Int = VaultCrypto.DEFAULT_KDF_ITERATIONS,
    ): EncryptedVaultEnvelope

    fun decryptEnvelope(
        envelope: EncryptedVaultEnvelope,
        masterSecret: String,
    ): VaultPayload

    fun decryptEnvelopeWithKey(
        envelope: EncryptedVaultEnvelope,
        masterSecret: String,
    ): Pair<VaultPayload, ByteArray>

    fun encryptPayloadWithKey(
        payload: VaultPayload,
        key: ByteArray,
        saltBase64: String,
        iterations: Int,
    ): EncryptedVaultEnvelope

    fun parseEnvelope(jsonText: String): EncryptedVaultEnvelope?

    fun envelopeToJson(envelope: EncryptedVaultEnvelope): String
}

object JvmVaultCipher : VaultCipher {
    @OptIn(ExperimentalSerializationApi::class)
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    override fun createNewVault(
        payload: VaultPayload,
        masterSecret: String,
        iterations: Int,
    ): Pair<EncryptedVaultEnvelope, ByteArray> {
        val salt = VaultCrypto.generateSalt()
        val saltBase64 = VaultCrypto.bytesToBase64(salt)
        val key = VaultCrypto.deriveKey(masterSecret, salt, iterations)
        val envelope = encryptPayloadWithKey(payload, key, saltBase64, iterations)
        return envelope to key
    }

    override fun encryptPayload(
        payload: VaultPayload,
        masterSecret: String,
        iterations: Int,
    ): EncryptedVaultEnvelope {
        val (envelope, key) = createNewVault(payload, masterSecret, iterations)
        VaultCrypto.wipe(key)
        return envelope
    }

    override fun decryptEnvelope(
        envelope: EncryptedVaultEnvelope,
        masterSecret: String,
    ): VaultPayload {
        val (payload, key) = decryptEnvelopeWithKey(envelope, masterSecret)
        VaultCrypto.wipe(key)
        return payload
    }

    override fun decryptEnvelopeWithKey(
        envelope: EncryptedVaultEnvelope,
        masterSecret: String,
    ): Pair<VaultPayload, ByteArray> {
        require(envelope.isValid()) { "Not a valid iSecure vault envelope." }
        val salt = VaultCrypto.base64ToBytes(envelope.salt)
        val iv = VaultCrypto.base64ToBytes(envelope.iv)
        val ciphertext = VaultCrypto.base64ToBytes(envelope.ciphertext)
        val key = VaultCrypto.deriveKey(masterSecret, salt, envelope.iterations)
        return try {
            val plaintextBytes = VaultCrypto.aesGcmDecrypt(key, iv, ciphertext)
            val plaintext = plaintextBytes.toString(Charsets.UTF_8)
            VaultCrypto.wipe(plaintextBytes)
            val payload = json.decodeFromString(VaultPayload.serializer(), plaintext)
            payload to key
        } catch (e: Exception) {
            VaultCrypto.wipe(key)
            throw e
        }
    }

    override fun encryptPayloadWithKey(
        payload: VaultPayload,
        key: ByteArray,
        saltBase64: String,
        iterations: Int,
    ): EncryptedVaultEnvelope {
        val iv = VaultCrypto.generateIv()
        val plaintextBytes = json.encodeToString(VaultPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        val ciphertext = try {
            VaultCrypto.aesGcmEncrypt(key, iv, plaintextBytes)
        } finally {
            VaultCrypto.wipe(plaintextBytes)
        }
        return EncryptedVaultEnvelope(
            version = 2,
            kdf = "PBKDF2-SHA256",
            iterations = iterations,
            salt = saltBase64,
            iv = VaultCrypto.bytesToBase64(iv),
            ciphertext = VaultCrypto.bytesToBase64(ciphertext),
        )
    }

    override fun parseEnvelope(jsonText: String): EncryptedVaultEnvelope? = try {
        val parsed = json.decodeFromString(EncryptedVaultEnvelope.serializer(), jsonText)
        if (parsed.isValid()) parsed else null
    } catch (_: Exception) {
        null
    }

    override fun envelopeToJson(envelope: EncryptedVaultEnvelope): String =
        json.encodeToString(EncryptedVaultEnvelope.serializer(), envelope)
}
