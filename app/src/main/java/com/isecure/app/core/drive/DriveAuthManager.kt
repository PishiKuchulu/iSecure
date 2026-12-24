package com.isecure.app.core.drive

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface DriveAuthProvider {
    suspend fun authorize(): String
    fun onHostResumed() {}
}

/**
 * Native Google OAuth authorization using Google Identity Authorization API
 * with minimal `drive.file` scope. The returned access token lives strictly
 * in RAM. Includes AUD-022 cancellation slot cleanup and resume orphan guard.
 */
class AndroidDriveAuthManager(private val activity: ComponentActivity) : DriveAuthProvider {
    @Volatile
    private var pendingToken: CompletableDeferred<String>? = null

    private val launcher = activity.registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val deferred = pendingToken
        pendingToken = null
        if (deferred == null) return@registerForActivityResult
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) {
            deferred.completeExceptionally(Exception("Google sign-in was cancelled."))
            return@registerForActivityResult
        }
        try {
            val authResult = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken
            if (token.isNullOrEmpty()) {
                deferred.completeExceptionally(Exception("Google did not return an access token."))
            } else {
                deferred.complete(token)
            }
        } catch (e: Exception) {
            deferred.completeExceptionally(Exception("Google sign-in failed: ${e.message}"))
        }
    }

    override fun onHostResumed() {
        val orphan = pendingToken
        if (orphan != null && orphan.isActive) {
            // ActivityResult always arrives before onResume when delivered.
            pendingToken = null
            orphan.completeExceptionally(
                Exception("Google sign-in did not complete. Please try again."),
            )
        }
    }

    override suspend fun authorize(): String {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        val result = suspendCancellableCoroutine<AuthorizationResult> { cont ->
            Identity.getAuthorizationClient(activity)
                .authorize(request)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener {
                    if (cont.isActive) {
                        cont.resumeWithException(
                            Exception("Google authorization failed: ${it.message}"),
                        )
                    }
                }
        }
        if (!result.hasResolution()) {
            return result.accessToken?.takeIf { it.isNotEmpty() }
                ?: throw Exception("Google did not return an access token.")
        }
        if (pendingToken != null) {
            throw Exception("A Google sign-in is already in progress.")
        }
        val pendingIntent = result.pendingIntent
            ?: throw Exception("Google sign-in did not provide a resolution.")
        val deferred = CompletableDeferred<String>()
        pendingToken = deferred
        try {
            launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
        } catch (e: Exception) {
            if (pendingToken === deferred) pendingToken = null
            throw Exception("Could not open Google sign-in: ${e.message}")
        }
        return try {
            deferred.await()
        } finally {
            // AUD-022: release the slot if coroutine times out / cancels before callback.
            if (pendingToken === deferred) pendingToken = null
        }
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
