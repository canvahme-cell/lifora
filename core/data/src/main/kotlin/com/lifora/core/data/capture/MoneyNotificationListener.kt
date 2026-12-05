package com.lifora.core.data.capture

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.lifora.core.common.ApplicationScope
import com.lifora.core.data.R
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.reminders.ReminderScheduler
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Reads notifications from bKash, Nagad, Rocket, banks and SMS (only when the user turned it on) and puts each money
 * movement in the Inbox as a proposal. Nothing is recorded until the user taps "Add as transaction".
 */
@AndroidEntryPoint
class MoneyNotificationListener : NotificationListenerService() {
    @Inject lateinit var inbox: InboxRepository

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName == packageName || !MoneyCapture.isEnabled(this)) return
        runCatching {
            val extras = n.notification.extras
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            val msg = MoneyMessages.parse(n.packageName + " " + title, "$title $text") ?: return
            if (!MoneyCapture.firstTime(this, msg, text)) return
            scope.launch {
                runCatching {
                    inbox.capture(MoneyCapture.header(msg) + "\n" + text.trim())
                    ReminderScheduler.show(this@MoneyNotificationListener, 7703, getString(R.string.cap_notify_title), MoneyCapture.header(msg))
                }
            }
        }
    }
}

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
        val m = HEADER.find(text.lineSequence().firstOrNull().orEmpty()) ?: return null
        val rest = m.groupValues[4]
        val type = when {
            "cash out" in rest || "cash in" in rest -> "TRANSFER"
            m.groupValues[2] == "IN" -> "INCOME"
            else -> "EXPENSE"
        }
        return Triple(m.groupValues[1], type, m.groupValues[3])
    }
}
