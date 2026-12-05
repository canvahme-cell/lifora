package com.lifora.core.data.capture

import android.content.Context
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import java.math.BigDecimal

// Lifora does not read notifications: Google Play Protect blocks apps installed outside the Play Store that ask for
// notification access. bKash / Nagad / bank SMS reach the Inbox by sharing or pasting them instead.

/** The on/off switch, duplicate check, and the first line of the Inbox item that the app reads back. */
object MoneyCapture {
    private const val PREFS = "money_capture"

    fun isEnabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)
    fun setEnabled(c: Context, on: Boolean) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()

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
