package com.lifora.core.data.capture

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build

/**
 * "Copied text found: add it to the Inbox?" Lifora first looks only at the clipboard's description (what kind and
 * when; this does not read the text and shows no system notice), asks the user, and reads the text only after "Add".
 * Each copy is offered once; passwords / OTPs marked sensitive and text copied inside Lifora are never offered.
 */
object ClipOffer {
    private const val PREFS = "clip_offer"
    private const val MAX_AGE_MS = 30 * 60_000L

    fun isEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()

    /** Lifora went to the background now: only clips made after this came from other apps. */
    fun leftApp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("left_at", System.currentTimeMillis()).apply()

    /** Pure rule, unit tested. */
    fun shouldOffer(clipAt: Long, lastOffered: Long, leftAt: Long, now: Long, isText: Boolean, sensitive: Boolean): Boolean =
        isText && !sensitive && clipAt > 0 && clipAt > lastOffered && clipAt >= leftAt - 2_000 && now - clipAt in 0..MAX_AGE_MS

    /** True (and remembered, so it is asked once) when a new copy from another app is waiting. Does not read the text. */
    fun check(c: Context): Boolean {
        if (!isEnabled(c)) return false
        val cm = c.getSystemService(ClipboardManager::class.java) ?: return false
        val d = runCatching { cm.primaryClipDescription }.getOrNull() ?: return false
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sensitive = Build.VERSION.SDK_INT >= 33 && d.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        val ok = shouldOffer(d.timestamp, p.getLong("offered_at", 0), p.getLong("left_at", 0), System.currentTimeMillis(), d.hasMimeType("text/*"), sensitive)
        if (ok) p.edit().putLong("offered_at", d.timestamp).apply()
        return ok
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
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sensitive = Build.VERSION.SDK_INT >= 33 && d.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        val used = maxOf(p.getLong("offered_at", 0), p.getLong("filled_at", 0))
        if (!shouldFill(d.timestamp, used, p.getLong("left_at", 0), System.currentTimeMillis(), d.hasMimeType("text/*"), sensitive)) return null
        p.edit().putLong("filled_at", d.timestamp).putLong("offered_at", d.timestamp).apply()
        return read(c)
    }

    private const val FILL_AGE_MS = 5 * 60_000L

    /** Reads the copied text (Android may show "Lifora pasted from your clipboard": the user asked for it). */
    fun read(c: Context): String? = runCatching {
        val cm = c.getSystemService(ClipboardManager::class.java)
        cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(c)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(5000)
    }.getOrNull()
}
