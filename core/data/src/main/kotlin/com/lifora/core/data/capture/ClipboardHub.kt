package com.lifora.core.data.capture

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import com.lifora.core.data.R

/**
 * The one way Lifora copies and shares text. A copy is remembered as Lifora's own (so it is never offered back as
 * "copied in another app"), marked sensitive when asked (Android 13+ hides it from the clipboard preview), and
 * confirmed with "Copied" on Android 12 and older, where the system shows nothing. A share that cannot open says so.
 */
object ClipboardHub {
    /** Copies [text]. Returns false when the clipboard could not be used. */
    fun copy(context: Context, label: String, text: String, sensitive: Boolean = false, confirm: Boolean = true): Boolean {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= 33) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        val ok = runCatching { cm.setPrimaryClip(clip) }.isSuccess
        if (ok) ClipOffer.copiedInApp(context, text)
        // Android 13+ shows its own copy confirmation; older versions show nothing.
        if (confirm && Build.VERSION.SDK_INT <= 32) {
            Toast.makeText(context, if (ok) R.string.clip_copied else R.string.clip_copy_failed, Toast.LENGTH_SHORT).show()
        } else if (!ok) {
            Toast.makeText(context, R.string.clip_copy_failed, Toast.LENGTH_SHORT).show()
        }
        return ok
    }

    /** Opens the share sheet for [text]; tells the user when it cannot open. */
    fun share(context: Context, text: String, subject: String? = null): Boolean {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        subject?.takeIf { it.isNotBlank() }?.let { send.putExtra(Intent.EXTRA_SUBJECT, it) }
        val ok = runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!ok) Toast.makeText(context, R.string.clip_share_failed, Toast.LENGTH_SHORT).show()
        return ok
    }
}
