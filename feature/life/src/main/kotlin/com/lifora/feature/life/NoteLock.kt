package com.lifora.feature.life

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.lifora.core.model.records.Record
import com.lifora.feature.lock.findFragmentActivity

/** A secret note carries this tag: it opens only after fingerprint, face or the phone's screen lock. */
internal const val LOCK_TAG = "🔒"

internal val Record.locked: Boolean get() = LOCK_TAG in tags

internal fun Record.withLock(on: Boolean): Record = copy(tags = if (on) (tags - LOCK_TAG) + LOCK_TAG else tags - LOCK_TAG)

/** Asks for fingerprint / face / screen lock; [onOk] runs when it is you (or at once on a phone with no lock set). */
internal fun Context.confirmIdentity(title: String, subtitle: String, onOk: () -> Unit) {
    val auth = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    val activity = findFragmentActivity()
    val hasLock = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && BiometricManager.from(this).canAuthenticate(auth) == BiometricManager.BIOMETRIC_SUCCESS
    if (!hasLock || activity == null) { onOk(); return }
    com.lifora.core.ui.AppAway.promptStarted()
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            com.lifora.core.ui.AppAway.promptEnded()
            onOk()
        }
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = com.lifora.core.ui.AppAway.promptEnded()
    }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(subtitle).setAllowedAuthenticators(auth).build())
}
