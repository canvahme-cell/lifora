package com.lifora.app.money

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifora.app.R

/** The heads-up money notification and its one-tap actions, shared by the capture paths and the pop-up's "Later". */
object MoneyNotify {
    const val CHANNEL = "money_heads_up"

    /** Posts the heads-up: tapping it re-opens the pop-up; Expense / Income add in one tap. */
    fun post(context: Context, inboxId: String, title: String, text: String, /** Without sound and without coming down over the screen. */ quiet: Boolean = false) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.a11y_money_channel), NotificationManager.IMPORTANCE_HIGH))
        }
        val reopen = PendingIntent.getActivity(
            context, inboxId.hashCode(),
            Intent(context, MoneyPopupActivity::class.java).putExtra("inboxId", inboxId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setSilent(quiet)
            .addAction(action(context, inboxId, "EXPENSE", context.getString(R.string.money_act_expense)))
            .addAction(action(context, inboxId, "INCOME", context.getString(R.string.money_act_income)))
            .setContentIntent(reopen).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(context).notify(inboxId.hashCode(), n) }
    }

    fun cancel(context: Context, inboxId: String) = runCatching { NotificationManagerCompat.from(context).cancel(inboxId.hashCode()) }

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
