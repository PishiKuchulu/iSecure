package com.isecure.app.core.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.isecure.app.core.crypto.Base64Codec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume

sealed interface BiometricStoreResult {
    data object Success : BiometricStoreResult
    data object Cancelled : BiometricStoreResult
    data object KeyInvalidated : BiometricStoreResult
    data class Error(val message: String) : BiometricStoreResult
}

sealed interface BiometricRetrieveResult {
    data class Success(val secret: String) : BiometricRetrieveResult
    data object Cancelled : BiometricRetrieveResult
    data object KeyInvalidated : BiometricRetrieveResult
    data class Error(val message: String) : BiometricRetrieveResult
}

interface BiometricService {
    fun isAvailable(): Boolean
    fun hasStoredSecret(): Boolean
    suspend fun storeSecret(
        secret: String,
        title: String,
        subtitle: String,
        cancelLabel: String,
    ): BiometricStoreResult

    suspend fun retrieveSecret(
        title: String,
        subtitle: String,
        cancelLabel: String,
    ): BiometricRetrieveResult

    fun clearSecret()
}

/**
 * Hardware-backed biometric unlock using Android Keystore AES-256-GCM bound
 * strictly to `BIOMETRIC_STRONG` (Class 3) with per-use `CryptoObject` auth.
 *
 * Uses the exact same Keystore alias (`isecure_biometric_key`) and prefs
 * (`isecure_biometric` / `iv` / `ct`) as Capacitor v2.0.8 for in-place upgrade.
 *
 * Never passes `BIOMETRIC_WEAK` with a `CryptoObject` (which crashes with
 * `IllegalArgumentException` on Android 11+ Xiaomi/MIUI Class-2 sensors), and
 * explicitly wipes & reports [KeyPermanentlyInvalidatedException].
 */
class AndroidBiometricService(private val activity: FragmentActivity) : BiometricService {
    private val promptActive = AtomicBoolean(false)

    private fun prefs() = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun isAvailable(): Boolean =
        BiometricManager.from(activity).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG,
        ) == BiometricManager.BIOMETRIC_SUCCESS

    override fun hasStoredSecret(): Boolean =
        prefs().getString(PREF_IV, null) != null &&
            prefs().getString(PREF_CT, null) != null

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return keyStore.getKey(KEY_ALIAS, null) as SecretKey
        }
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            builder.setInvalidatedByBiometricEnrollment(true)
        }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore",
        )
        generator.init(builder.build())
        return generator.generateKey()
    }

    private sealed interface PromptOutcome {
        data class Success(val decrypted: String?) : PromptOutcome
        data object Cancelled : PromptOutcome
        data class Error(val message: String) : PromptOutcome
    }

    private suspend fun runPrompt(
        cipher: Cipher,
        encrypting: Boolean,
        plainText: String?,
        title: String,
        subtitle: String,
        cancelLabel: String,
    ): PromptOutcome = withContext(Dispatchers.Main) {
        if (!promptActive.compareAndSet(false, true)) {
            return@withContext PromptOutcome.Error("Biometric prompt is already active.")
        }
        try {
            suspendCancellableCoroutine<PromptOutcome> { cont ->
                val executor = ContextCompat.getMainExecutor(activity)
                val prompt = BiometricPrompt(
                    activity,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            if (!cont.isActive) return
                            val isCancel = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                                errorCode == BiometricPrompt.ERROR_CANCELED
                            if (isCancel) {
                                cont.resume(PromptOutcome.Cancelled)
                            } else {
                                cont.resume(PromptOutcome.Error(errString.toString()))
                            }
                        }

                        override fun onAuthenticationSucceeded(
                            result: BiometricPrompt.AuthenticationResult,
                        ) {
                            if (!cont.isActive) return
                            try {
                                val authed = result.cryptoObject?.cipher
                                if (authed == null) {
                                    cont.resume(PromptOutcome.Error("Missing crypto object"))
                                    return
                                }
                                if (encrypting) {
                                    val secretBytes = plainText!!.toByteArray(Charsets.UTF_8)
                                    val ct = try {
                                        authed.doFinal(secretBytes)
                                    } finally {
                                        secretBytes.fill(0)
                                    }
                                    prefs().edit()
                                        .putString(PREF_IV, Base64Codec.encode(authed.iv))
                                        .putString(PREF_CT, Base64Codec.encode(ct))
                                        .apply()
                                    cont.resume(PromptOutcome.Success(null))
                                } else {
                                    val storedCt = prefs().getString(PREF_CT, null)
                                    if (storedCt == null) {
                                        cont.resume(PromptOutcome.Error("No stored secret"))
                                        return
                                    }
                                    val plainBytes = authed.doFinal(Base64Codec.decode(storedCt))
                                    val plain = plainBytes.toString(Charsets.UTF_8)
                                    plainBytes.fill(0)
                                    cont.resume(PromptOutcome.Success(plain))
                                }
                            } catch (e: Exception) {
                                cont.resume(PromptOutcome.Error(e.message ?: "Biometric operation failed"))
                            }
                        }
                    },
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setNegativeButtonText(cancelLabel)
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .build()

                cont.invokeOnCancellation {
                    runCatching { prompt.cancelAuthentication() }
                }
                try {
                    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
                } catch (e: Exception) {
                    if (cont.isActive) {
                        cont.resume(PromptOutcome.Error(e.message ?: "Could not show biometric prompt"))
                    }
                }
            }
        } finally {
            promptActive.set(false)
        }
    }

    override suspend fun storeSecret(
        secret: String,
        title: String,
        subtitle: String,
        cancelLabel: String,
    ): BiometricStoreResult {
        if (secret.isEmpty()) return BiometricStoreResult.Error("Nothing to store")
        val cipher = try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            clearSecret()
            return BiometricStoreResult.KeyInvalidated
        } catch (e: Exception) {
            return BiometricStoreResult.Error(e.message ?: "Could not prepare biometric key")
        }
        return when (val out = runPrompt(cipher, true, secret, title, subtitle, cancelLabel)) {
            is PromptOutcome.Success -> BiometricStoreResult.Success
            PromptOutcome.Cancelled -> BiometricStoreResult.Cancelled
            is PromptOutcome.Error -> BiometricStoreResult.Error(out.message)
        }
    }

    override suspend fun retrieveSecret(
        title: String,
        subtitle: String,
        cancelLabel: String,
    ): BiometricRetrieveResult {
        val ivB64 = prefs().getString(PREF_IV, null)
        val ctB64 = prefs().getString(PREF_CT, null)
        if (ivB64 == null || ctB64 == null) {
            return BiometricRetrieveResult.Error("No stored secret")
        }
        val cipher = try {
            val iv = Base64Codec.decode(ivB64)
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            clearSecret()
            return BiometricRetrieveResult.KeyInvalidated
        } catch (e: Exception) {
            return BiometricRetrieveResult.Error(e.message ?: "Could not prepare biometric unlock")
        }
        return when (val out = runPrompt(cipher, false, null, title, subtitle, cancelLabel)) {
            is PromptOutcome.Success -> {
                val value = out.decrypted
                if (value != null) {
                    BiometricRetrieveResult.Success(value)
                } else {
                    BiometricRetrieveResult.Error("Empty secret")
                }
            }
            PromptOutcome.Cancelled -> BiometricRetrieveResult.Cancelled
            is PromptOutcome.Error -> BiometricRetrieveResult.Error(out.message)
        }
    }

    override fun clearSecret() {
        prefs().edit().clear().apply()
        try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        } catch (_: Exception) {
            // Best effort: without the ciphertext, the Keystore key alone is useless.
        }
    }

    companion object {
        const val KEY_ALIAS = "isecure_biometric_key"
        const val PREFS = "isecure_biometric"
        const val PREF_IV = "iv"
        const val PREF_CT = "ct"
    }
}
