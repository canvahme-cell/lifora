package com.lifora.core.data.capture

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import java.security.MessageDigest

/**
 * "Copied text found: add it to the Inbox?" Lifora first looks only at the clipboard's description (what kind and
 * when; this does not read the text and shows no system notice), asks the user, and reads the text only after "Add".
 * Each copy is offered once: it counts as offered when the question is actually shown (or answered), not when it is
 * found, so a question that never appeared (locked, another sheet open, the screen turned) is asked next time.
 * Passwords / OTPs marked sensitive and text copied inside Lifora are never offered. Phones that give a copy no time
 * are recognised by a fingerprint of the copy instead.
 */
object ClipOffer {
    private const val PREFS = "clip_offer"
    private const val MAX_AGE_MS = 30 * 60_000L

    fun isEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()

    /** Lifora (or its floating sheet) went to the background now: only clips made after this came from other apps. */
    fun leftApp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("left_at", System.currentTimeMillis()).apply()

    /** Lifora itself copied [text] now: never offer it back. */
    fun copiedInApp(c: Context, text: String) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .putLong("own_at", System.currentTimeMillis()).putString("own_hash", hash(text)).apply()

    /** Pure rule, unit tested. [ownAt] is when Lifora last copied something itself. */
    fun shouldOffer(clipAt: Long, lastOffered: Long, leftAt: Long, now: Long, isText: Boolean, sensitive: Boolean, ownAt: Long = 0): Boolean =
        isText && !sensitive && clipAt > 0 && clipAt > lastOffered && clipAt >= leftAt - 2_000 && now - clipAt in 0..MAX_AGE_MS &&
            !(ownAt > 0 && kotlin.math.abs(clipAt - ownAt) < 2_000)

    /** Pure rule for copies without a time, unit tested: offer a fingerprint not offered before and not Lifora's own. */
    fun shouldOfferByPrint(print: String, lastOffered: String?, own: String?, isText: Boolean, sensitive: Boolean): Boolean =
        isText && !sensitive && print.isNotEmpty() && print != lastOffered && print != own

    /**
     * True when a new copy from another app is waiting. It is not yet counted as offered: call [markOffered] when the
     * question is on screen (or answered). Does not read the text, except on Android 11 and older for a copy without a
     * time (Android shows no notice there).
     */
    fun check(c: Context): Boolean {
        if (!isEnabled(c)) return false
        val cm = c.getSystemService(ClipboardManager::class.java) ?: return false
        val d = runCatching { cm.primaryClipDescription }.getOrNull() ?: return false
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (ClipboardHub.isOwn(d)) return false
        val sensitive = isSensitive(d)
        val isText = d.hasMimeType("text/*")
        val stamp: String
        val ok = if (d.timestamp > 0) {
            stamp = "t:${d.timestamp}"
            shouldOffer(d.timestamp, p.getLong("offered_at", 0), p.getLong("left_at", 0), System.currentTimeMillis(), isText, sensitive, p.getLong("own_at", 0))
        } else {
            val print = fingerprint(c, d)
            stamp = "p:$print"
            shouldOfferByPrint(print, p.getString("offered_print", null), p.getString("own_hash", null), isText, sensitive)
        }
        p.edit().putString("pending", if (ok) stamp else null).apply()
        return ok
    }

    /** The question about the waiting copy is on screen, or was answered: it is not asked again. */
    fun markOffered(c: Context) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stamp = p.getString("pending", null) ?: return
        val e = p.edit().remove("pending")
        when {
            stamp.startsWith("t:") -> stamp.removePrefix("t:").toLongOrNull()?.let { e.putLong("offered_at", maxOf(it, p.getLong("offered_at", 0))) }
            stamp.startsWith("p:") -> e.putString("offered_print", stamp.removePrefix("p:"))
        }
        e.apply()
    }

    /** Pure rule for the floating sheet's fill-in, unit tested: a fresh copy (5 min) from another app, used once. */
    fun shouldFill(clipAt: Long, lastUsed: Long, leftAt: Long, now: Long, isText: Boolean, sensitive: Boolean): Boolean =
        isText && !sensitive && clipAt > 0 && clipAt > lastUsed && clipAt >= leftAt - 2_000 && now - clipAt in 0..FILL_AGE_MS

    /**
     * The floating sheet was opened empty (tile, widget, launcher shortcut) while it has focus: text copied in another
     * app in the last few minutes is put in for the user, who can remove it. Each copy is used once, and the in-app
     * question is then not asked about it again. Call only when the window has focus (Android rule).
     */
    fun recentForSheet(c: Context): String? {
        if (!isEnabled(c)) return null
        val cm = c.getSystemService(ClipboardManager::class.java) ?: return null
        val d = runCatching { cm.primaryClipDescription }.getOrNull() ?: return null
        if (ClipboardHub.isOwn(d)) return null
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val used = maxOf(p.getLong("offered_at", 0), p.getLong("filled_at", 0))
        if (!shouldFill(d.timestamp, used, p.getLong("left_at", 0), System.currentTimeMillis(), d.hasMimeType("text/*"), isSensitive(d))) return null
        val own = p.getLong("own_at", 0)
        if (own > 0 && kotlin.math.abs(d.timestamp - own) < 2_000) return null
        p.edit().putLong("filled_at", d.timestamp).putLong("offered_at", d.timestamp).apply()
        return read(c)
    }

    private const val FILL_AGE_MS = 5 * 60_000L

    /** Reads the copied text (Android may show "Lifora pasted from your clipboard": the user asked for it). */
    fun read(c: Context): String? = runCatching {
        val cm = c.getSystemService(ClipboardManager::class.java)
        cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(5000)
    }.getOrNull()

    /** SHA-256 of the trimmed text, so a copy can be recognised without keeping it. */
    fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.trim().toByteArray()).joinToString("") { "%02x".format(it) }

    /** Marked sensitive (passwords, OTPs, the Vault); the same extra is used on every Android version. */
    internal fun isSensitive(d: ClipDescription) = d.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true

    /** What tells this copy apart from the last one: its time, or its fingerprint when the phone gives no time. */
    internal fun stamp(c: Context, d: ClipDescription): String = if (d.timestamp > 0) "t:${d.timestamp}" else "p:" + fingerprint(c, d)

    /**
     * A copy without a time: on Android 11 and older the text's own hash (reading shows no notice there); on newer
     * versions, where reading would show "pasted from your clipboard" each time, what the description says about it.
     */
    private fun fingerprint(c: Context, d: ClipDescription): String =
        if (Build.VERSION.SDK_INT < 31) read(c)?.let { hash(it) }.orEmpty()
        else hash("desc:" + d.label + ":" + (0 until d.mimeTypeCount).joinToString(",") { d.getMimeType(it) })
}
