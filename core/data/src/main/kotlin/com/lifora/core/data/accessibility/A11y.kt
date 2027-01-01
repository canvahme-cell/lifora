package com.lifora.core.data.accessibility

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Each Accessibility feature, each off until the user turns it on. */
enum class A11yFeature { CLIPS, PASTE, SHORTCUT, FOCUS, PRAYER, HABITS, MONEY, AI, VAULT }

/**
 * Lifora's Accessibility switches (kept on the phone). The service only does what is turned on here; with every
 * switch off it does nothing at all.
 */
object A11ySettings {
    private const val PREFS = "a11y"
    private val state = MutableStateFlow<Map<A11yFeature, Boolean>?>(null)

    fun flow(c: Context): StateFlow<Map<A11yFeature, Boolean>?> { load(c); return state.asStateFlow() }

    fun on(c: Context, f: A11yFeature): Boolean = load(c)[f] == true

    fun set(c: Context, f: A11yFeature, on: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(f.name, on).apply()
        state.value = load(c, fresh = true)
    }

    /** Apps kept closed during the jamaat window, and whether they are closed (true) or only reminded (false). */
    fun prayerApps(c: Context): Set<String> = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet("prayer_apps", emptySet()).orEmpty()
    fun setPrayerApps(c: Context, apps: Set<String>) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("prayer_apps", apps).apply()
    fun prayerClose(c: Context): Boolean = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("prayer_close", false)
    fun setPrayerClose(c: Context, close: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("prayer_close", close).apply()

    @Synchronized
    private fun load(c: Context, fresh: Boolean = false): Map<A11yFeature, Boolean> {
        if (!fresh) state.value?.let { return it }
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val m = A11yFeature.entries.associateWith { p.getBoolean(it.name, false) }
        state.value = m
        return m
    }

    /** The service's own class (in the app module). */
    const val SERVICE = "com.lifora.app.access.LiforaAccessibilityService"

    /** Whether Lifora's service is turned on in Android's Accessibility settings. */
    fun serviceOn(c: Context): Boolean {
        val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val me = ComponentName(c.packageName, SERVICE)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }
}

/** The Accessibility features' small rules, pure and unit tested. */
object A11yRules {
    private val COPY = Regex("""^\s*(copy|copy text|copy link|copy to clipboard|কপি|কপি করুন|কপি করুন লিংক|copied|কপি হয়েছে|copied to clipboard)\s*$""", RegexOption.IGNORE_CASE)

    /**
     * A click (or Android's "Copied" pop-up) that copies: a view named exactly like a copy button, in English, Bangla
     * or the phone's own language ([systemCopy], Android's "Copy" string).
     */
    fun isCopy(texts: List<CharSequence?>, systemCopy: String?): Boolean = texts.filterNotNull().map { it.toString() }.any { t ->
        COPY.matches(t) || (!systemCopy.isNullOrBlank() && t.trim().equals(systemCopy.trim(), ignoreCase = true))
    }

    /**
     * Android's own "Text copied" announcement (Android 13+) or an app's "Copied" toast. Not "… pasted from your
     * clipboard", which Android shows when an app reads the clipboard.
     */
    fun isCopiedNotice(text: CharSequence?): Boolean {
        val t = text?.toString()?.lowercase().orEmpty()
        if (t.isBlank() || t.length > 80 || "paste" in t || "পেস্ট" in t) return false
        return "copied" in t || "কপি করা হয়েছে" in t || "কপি হয়েছে" in t
    }

    /**
     * [clip] put into a field's [text] at its cursor or over its selection ([start]..[end]; -1 = no cursor: at the end).
     * Returns the new text and where the cursor goes.
     */
    fun insert(text: String, start: Int, end: Int, clip: String): Pair<String, Int> {
        val s = if (start < 0 || start > text.length) text.length else start
        val e = if (end < s || end > text.length) s else end
        return (text.substring(0, s) + clip + text.substring(e)) to (s + clip.length)
    }

    /** The text seen on a screen as lines: blank and repeated ones left out, at most [max] characters. */
    fun screenText(texts: List<CharSequence?>, max: Int): String {
        val seen = LinkedHashSet<String>()
        texts.forEach { t -> t?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { seen.add(it) } }
        return seen.joinToString("\n").take(max)
    }

    /** A mobile-money screen that says the payment went through. */
    fun isSuccess(text: String): Boolean {
        val t = text.lowercase()
        return Regex("""(?<!un)(?<!not )success|সফল(?! হয়নি)|সম্পন্ন|has been (?:purchased|activated|recharged)|npsb transfer""").containsMatchIn(t)
    }

    /**
     * Apps whose success screens can go to the Inbox — the shared catalog in [com.lifora.core.model.finance.MoneyApps],
     * also used to filter notifications. An unknown or renamed package simply never triggers (the SMS path still covers
     * that bank). Most bank transfers also arrive by SMS.
     */
    val MONEY_APPS = com.lifora.core.model.finance.MoneyApps.PACKAGE_NAMES

    /**
     * The username field for the password field at [passIndex] among a form's fields in screen order ([isPassword] for
     * each): the nearest field before it that is not a password, else null.
     */
    fun usernameIndex(isPassword: List<Boolean>, passIndex: Int): Int? {
        if (passIndex !in isPassword.indices) return null
        return (passIndex - 1 downTo 0).firstOrNull { !isPassword[it] }
    }

    /** Address-bar view ids of the common browsers. */
    val URL_BARS = listOf(
        "com.android.chrome:id/url_bar", "com.brave.browser:id/url_bar", "com.microsoft.emmx:id/url_bar",
        "com.chrome.beta:id/url_bar", "com.opera.browser:id/url_field", "com.kiwibrowser.browser:id/url_bar",
        "org.mozilla.firefox:id/mozac_browser_toolbar_url_view", "com.sec.android.app.sbrowser:id/location_bar_edit_text",
    )

    /** What an address bar shows, as a link (it often hides "https://"), or null when it is a search or empty. */
    fun urlFromBar(shown: String?): String? {
        val t = shown?.trim().orEmpty()
        if (t.isEmpty() || t.contains(' ')) return null
        if (t.startsWith("http://") || t.startsWith("https://")) return t
        return if (Regex("""^[\w-]+(\.[\w-]+)+(/\S*)?$""").matches(t)) "https://$t" else null
    }
}
