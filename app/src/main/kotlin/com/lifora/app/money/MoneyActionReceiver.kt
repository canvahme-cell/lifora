package com.lifora.app.money

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.lifora.core.model.smart.SmartKind
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Handles the quick-action buttons on a capture's heads-up notification: add the captured money straight to Finance as
 * an expense or income, in one tap, and clear the notification. "Move" and "Edit" open the app instead (the from/to
 * accounts are chosen there), so they are plain content intents, not this receiver.
 */
class MoneyActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val inboxId = intent.getStringExtra(EXTRA_INBOX_ID) ?: return
        val kind = runCatching { SmartKind.valueOf(intent.getStringExtra(EXTRA_KIND).orEmpty()) }.getOrNull() ?: return
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        val appCtx = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entry = EntryPointAccessors.fromApplication(appCtx, MoneyCaptureEntry::class.java)
                val item = runCatching { entry.inbox().items.first() }.getOrNull()?.firstOrNull { it.id == inboxId }
                if (item != null) {
                    val proposal = entry.smart().analyzeItem(item).copy(kind = kind)
                    runCatching { entry.smart().accept(item, proposal, corrected = true) }
                }
                runCatching { NotificationManagerCompat.from(appCtx).cancel(notifId) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.lifora.app.money.ADD"
        const val EXTRA_INBOX_ID = "inboxId"
        const val EXTRA_KIND = "kind"
        const val EXTRA_NOTIF_ID = "notifId"
    }
}
