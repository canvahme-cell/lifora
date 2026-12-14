package com.lifora.app.money

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifora.app.MainActivity
import com.lifora.app.R
import com.lifora.app.widget.QUICK_ACTION
import com.lifora.core.data.capture.MoneyCapture
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * Reads bKash / Nagad / bank transaction SMS into the Inbox, once each, so the person can add them to Finance with one
 * tap. It does nothing until the person turns "Read transaction SMS" on (and grants the SMS permission); it never reads
 * OTP, PIN or any other message [MoneyMessages.parse] does not recognise as a money movement.
 */
class SmsMoneyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!MoneyCapture.isEnabled(context)) return

        val parts = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull()
        if (parts.isNullOrEmpty()) return
        // A long SMS arrives in several parts: join their bodies, keep the first part's sender.
        val sender = parts.first().originatingAddress.orEmpty()
        val body = parts.joinToString("") { it.messageBody.orEmpty() }

        val m = MoneyMessages.parse(sender, body) ?: return

        val appCtx = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entry = EntryPointAccessors.fromApplication(appCtx, MoneyCaptureEntry::class.java)
                val res = runCatching { entry.moneyReconciler().ingest(m, body) }.getOrNull()
                // A newly added entry: show the on-screen pop-up if allowed, else a heads-up notification.
                val id = res?.inboxId
                if (id != null && !res.merged && !MoneyPopup.show(appCtx, id)) notify(appCtx, m, id)
            } finally {
                pending.finish()
            }
        }
    }

    /** A notification matching the one the Accessibility helper posts, so both capture paths feel the same. */
    private fun notify(context: Context, m: MoneyMessage, id: String) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            // IMPORTANCE_HIGH → a heads-up pop-up with sound the moment money is captured.
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.a11y_money_channel), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val amount = BigDecimal.valueOf(m.amountMinor).movePointLeft(2).stripTrailingZeros().toPlainString()
        val provider = m.provider.name.lowercase().replaceFirstChar { it.uppercase() }
        val open = PendingIntent.getActivity(
            context, id.hashCode(),
            Intent(context, MainActivity::class.java).setAction(QUICK_ACTION)
                .setData(Uri.parse("lifora://quick/inbox")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(if (m.incoming) R.string.a11y_money_in else R.string.a11y_money_out, provider, amount))
            .setContentText(context.getString(R.string.a11y_money_text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(MoneyNotify.action(context, id, "EXPENSE", context.getString(R.string.money_act_expense)))
            .addAction(MoneyNotify.action(context, id, "INCOME", context.getString(R.string.money_act_income)))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(context).notify(id.hashCode(), n) }
    }

    private companion object {
        // Heads-up channel shared with the Accessibility helper (LiforaAccessibilityService.MONEY_CHANNEL).
        const val CHANNEL = "money_heads_up"
    }
}
