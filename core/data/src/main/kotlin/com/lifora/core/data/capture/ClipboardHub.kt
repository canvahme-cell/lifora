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
 * The one way Lifora copies and shares text, and takes copies into the clipboard history. A copy made in Lifora is
 * labelled as Lifora's own (so it is never offered or captured back), kept in the history unless it is sensitive,
 * marked sensitive when asked (Android 13+ hides it from the clipboard preview), and confirmed with "Copied" on
 * Android 12 and older, where the system shows nothing. A share that cannot open says so.
 *
 * Android lets an app read the clipboard only while it is in front (or is the keyboard). So copies made in other apps
 * are taken when Lifora comes to the front ([captureIfNew]) or when the user asks (notification, tile: [grab]).
 */
object ClipboardHub {
    /** Label prefix of Lifora's own copies. */
    const val OWN = "lifora:"
    private const val PREFS = "clip_hub"

    fun isOwn(d: ClipDescription): Boolean = d.label?.toString()?.startsWith(OWN) == true

    /** Copies [text]. Returns false when the clipboard could not be used. */
    fun copy(context: Context, label: String, text: String, sensitive: Boolean = false, confirm: Boolean = true): Boolean {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText(OWN + label, text)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        val ok = runCatching { cm.setPrimaryClip(clip) }.isSuccess
        if (ok) {
            if (!sensitive) ClipOffer.copiedInApp(context, text)
            runCatching { ClipHistoryRepository.from(context).addLater(text, "in_app", sensitive) }
        }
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

    /**
     * Lifora came to the front (call only while a window has focus): a copy made in another app since the last look
     * goes into the history by itself, when the capture mode is "save by itself". Sensitive copies, Lifora's own and
     * the same copy again are skipped. Reads the text only when the copy is new.
     */
    fun captureIfNew(context: Context) {
        val repo = runCatching { ClipHistoryRepository.from(context) }.getOrNull() ?: return
        val s = repo.settings.value
        if (!s.enabled || s.capture != "AUTO") return
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val d = runCatching { cm.primaryClipDescription }.getOrNull() ?: return
        if (isOwn(d) || ClipOffer.isSensitive(d) || !d.hasMimeType("text/*")) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stamp = ClipOffer.stamp(context, d)
        if (stamp == p.getString("captured", null)) return
        p.edit().putString("captured", stamp).apply()
        val text = ClipOffer.read(context) ?: return
        repo.addLater(text, "focus")
    }

    /** What [grab] did, for its short message. */
    enum class Grab { SAVED, EMPTY, SENSITIVE, NOT_KEPT }

    /**
     * The user asked to save what is copied now (notification, tile, bubble). Call only while a window has focus.
     * [then] runs on a background thread with the result.
     */
    fun grab(context: Context, source: String, then: (Grab) -> Unit) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val d = runCatching { cm?.primaryClipDescription }.getOrNull()
        if (d == null) { then(Grab.EMPTY); return }
        if (ClipOffer.isSensitive(d)) { then(Grab.SENSITIVE); return }
        val text = ClipOffer.read(context)
        if (text.isNullOrBlank()) { then(Grab.EMPTY); return }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("captured", ClipOffer.stamp(context, d)).apply()
        save(context, text, source, then)
    }

    /**
     * A copy was just made in another app (seen by Lifora's Accessibility service): saved quietly when it is new, not
     * Lifora's own and not sensitive. Call only while a window has focus. [then] gets null when nothing was saved.
     */
    fun grabNew(context: Context, then: (Grab?) -> Unit) {
        val repo = runCatching { ClipHistoryRepository.from(context) }.getOrNull()
        if (repo == null || !repo.settings.value.enabled) { then(null); return }
        val cm = context.getSystemService(ClipboardManager::class.java)
        val d = runCatching { cm?.primaryClipDescription }.getOrNull()
        if (d == null || isOwn(d) || ClipOffer.isSensitive(d) || !d.hasMimeType("text/*")) { then(null); return }
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stamp = ClipOffer.stamp(context, d)
        if (stamp == p.getString("captured", null)) { then(null); return }
        p.edit().putString("captured", stamp).apply()
        val text = ClipOffer.read(context)
        if (text.isNullOrBlank()) { then(null); return }
        save(context, text, "auto", then)
    }

    /** Text handed to Lifora (selected text, Share): kept without reading the clipboard. */
    fun save(context: Context, text: String, source: String, then: (Grab) -> Unit) {
        ClipHistoryRepository.from(context).addLater(text, source) { c -> then(if (c != null) Grab.SAVED else Grab.NOT_KEPT) }
    }
}
