package com.lifora.app.money

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.lifora.core.data.capture.MoneyCapture
import com.lifora.core.model.finance.MoneyMessages
import com.lifora.core.model.finance.MoneySource
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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
                val res = runCatching { entry.moneyReconciler().ingest(m, body, MoneySource.SMS) }.getOrNull()
                MoneyPopup.announce(appCtx, m, res)
            } finally {
                pending.finish()
            }
        }
    }
}
