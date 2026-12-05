package com.lifora.core.sync.google

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.lifora.core.sync.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The Drive answer: a token to use now, or a consent screen the user must see first. */
sealed interface DriveAccess {
    data class Granted(val token: String, val email: String?) : DriveAccess
    data class NeedsConsent(val intent: PendingIntent) : DriveAccess
}

class GoogleCancelled : Exception("cancelled")

object GoogleAuth {
    const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"

    /** False until the Google Cloud "Web application" client ID is built into the app. */
    val signInConfigured: Boolean get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()

    /** Shows Google's account picker and returns (ID token, raw nonce) for Supabase. */
    suspend fun idToken(activity: Activity): Pair<String, String> {
        val raw = ByteArray(24).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        val hashed = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hashed).build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (e: GetCredentialCancellationException) {
            throw GoogleCancelled()
        }
        val c = result.credential
        if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(c.data).idToken to raw
        }
        throw IllegalStateException("unexpected credential ${c.type}")
    }

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_APPDATA))).build()

    /** Asks for Drive access. Silent when already granted; otherwise returns the consent screen to show. */
    suspend fun drive(context: Context): DriveAccess {
        val r = Identity.getAuthorizationClient(context).authorize(request()).await()
        return r.toAccess()
    }

    /** Reads the answer of the consent screen. */
    fun driveFromIntent(context: Context, data: Intent?): DriveAccess =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data).toAccess()

    private fun AuthorizationResult.toAccess(): DriveAccess {
        val pi = pendingIntent
        return if (hasResolution() && pi != null) DriveAccess.NeedsConsent(pi)
        else DriveAccess.Granted(accessToken ?: throw IllegalStateException("no token"), toGoogleSignInAccount()?.email)
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { cont.resume(it) }
        addOnFailureListener { cont.resumeWithException(it) }
        addOnCanceledListener { cont.cancel() }
    }
}
