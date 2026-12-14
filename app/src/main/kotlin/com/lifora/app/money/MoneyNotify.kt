package com.lifora.app.money

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/** Builds the one-tap "Expense" / "Income" action buttons shared by the capture notifications. */
object MoneyNotify {
    fun action(context: Context, inboxId: String, kind: String, label: String): NotificationCompat.Action {
        val intent = Intent(context, MoneyActionReceiver::class.java)
            .setAction(MoneyActionReceiver.ACTION)
            .putExtra(MoneyActionReceiver.EXTRA_INBOX_ID, inboxId)
            .putExtra(MoneyActionReceiver.EXTRA_KIND, kind)
            .putExtra(MoneyActionReceiver.EXTRA_NOTIF_ID, inboxId.hashCode())
        val pi = PendingIntent.getBroadcast(
            context, (inboxId + kind).hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Action(0, label, pi)
    }
}
