package com.isecure.app.core.crypto

import com.isecure.app.core.model.EncryptedVaultEnvelope
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Byte-exact Kotlin implementation of the iSecure v2 crypto spec (`src/crypto.ts`):
 * - KDF: PBKDF2-HMAC-SHA256, 600,000 iterations by default, 16-byte salt
 * - Cipher: AES-256-GCM, 12-byte IV, 128-bit auth tag appended to ciphertext
 * - Encoding: standard Base64 via [Base64Codec] (API 23+ safe)
 *
 * PBKDF2 is hand-rolled over `HmacSHA256` using explicit UTF-8 bytes so
 * Persian/Unicode master passwords match WebCrypto identically across all
 * Android API levels and JDK versions.
 */
object VaultCrypto {
    const val DEFAULT_KDF_ITERATIONS = 600_000
    const val MIN_KDF_ITERATIONS = EncryptedVaultEnvelope.MIN_ITERATIONS
    const val MAX_KDF_ITERATIONS = EncryptedVaultEnvelope.MAX_ITERATIONS

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BYTES = 32
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }

    fun generateIv(): ByteArray = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }

    fun pbkdf2HmacSha256(
        password: ByteArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int = KEY_BYTES,
    ): ByteArray {
        require(iterations in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS) {
            "PBKDF2 iterations out of accepted range: $iterations"
        }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val hashLen = mac.macLength
        val derived = ByteArray(keyLengthBytes)
        var produced = 0
        var blockIndex = 1
        val blockBytes = ByteArray(4)

        while (produced < keyLengthBytes) {
            blockBytes[0] = (blockIndex ushr 24).toByte()
            blockBytes[1] = (blockIndex ushr 16).toByte()
            blockBytes[2] = (blockIndex ushr 8).toByte()
            blockBytes[3] = blockIndex.toByte()

            mac.update(salt)
            var u = mac.doFinal(blockBytes)
            val t = u.copyOf()
            repeat(iterations - 1) {
                u = mac.doFinal(u)
                for (j in t.indices) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }
            val take = minOf(hashLen, keyLengthBytes - produced)
            System.arraycopy(t, 0, derived, produced, take)
            produced += take
            blockIndex++
        }
        return derived
    }

    fun deriveKey(masterSecret: String, salt: ByteArray, iterations: Int): ByteArray {
        val passwordBytes = masterSecret.toByteArray(Charsets.UTF_8)
        return try {
            pbkdf2HmacSha256(passwordBytes, salt, iterations)
        } finally {
            wipe(passwordBytes)
        }
    }

    fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        return cipher.doFinal(plaintext)
    }

    fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        return cipher.doFinal(ciphertext)
    }

    fun bytesToBase64(bytes: ByteArray): String = Base64Codec.encode(bytes)

    fun base64ToBytes(b64: String): ByteArray = Base64Codec.decode(b64)

    fun wipe(bytes: ByteArray?) {
        bytes?.fill(0)
    }
}
