package com.lifora.core.data.capture

import android.content.Context
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import java.math.BigDecimal

// Money messages reach the Inbox three ways: the Accessibility helper reads a bKash / Nagad success screen; the SMS
// receiver reads a transaction SMS (when the user turns "Read transaction SMS" on — this switch gates it); or the user
// shares or pastes a message in. All of them run the text through MoneyMessages.parse and land here.

/** The on/off switch (used by the SMS receiver), duplicate check, and the first line of the Inbox item read back. */
object MoneyCapture {
    private const val PREFS = "money_capture"

    fun isEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)
    fun setEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()

    /** The soft switch for the notification listener (the real gate is the system notification-access grant). On by default. */
    fun isNotifEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("notif", true)
    fun setNotifEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("notif", on).apply()

    /** The soft switch for the on-screen capture pop-up (the real gate is the "Display over other apps" grant). On by default. */
    fun isPopupEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("popup", true)
    fun setPopupEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("popup", on).apply()

    /** The same message (by transaction id, else by text) is only captured once. */
    fun firstTime(c: Context, m: MoneyMessage, text: String): Boolean {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = m.reference.ifEmpty { text.hashCode().toString() }
        val seen = p.getStringSet("seen", emptySet()).orEmpty()
        if (key in seen) return false
        p.edit().putStringSet("seen", (seen + key).toList().takeLast(500).toSet()).apply()
        return true
    }

    fun header(m: MoneyMessage): String =
        "💳 ${m.provider.name} · ${if (m.incoming) "IN" else "OUT"} · ${BigDecimal.valueOf(m.amountMinor).movePointLeft(2).toPlainString()}" +
            (if (m.feeMinor > 0) " · fee ${BigDecimal.valueOf(m.feeMinor).movePointLeft(2).toPlainString()}" else "") +
            (m.kind.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "") +
            (m.counterparty.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "") +
            (m.reference.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "")

    private val HEADER = Regex("""^💳 (BKASH|NAGAD|ROCKET|BANK) · (IN|OUT) · ([0-9.]+)(.*)$""")

    /** (provider, transaction type, amount text, note) for an Inbox item made by [header], else null. */
    fun read(text: String): Triple<String, String, String>? {
        val m = HEADER.find(text.lineSequence().firstOrNull().orEmpty())
            ?: return MoneyMessages.parse("", text)?.let { read(header(it)) }
        val rest = m.groupValues[4]
        val type = when {
            "cash out" in rest || "cash in" in rest -> "TRANSFER"
            m.groupValues[2] == "IN" -> "INCOME"
            else -> "EXPENSE"
        }
        return Triple(m.groupValues[1], type, m.groupValues[3])
    }
}
