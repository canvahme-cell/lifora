package com.lifora.app.money

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.lifora.core.data.capture.MoneyCapture
import com.lifora.core.model.finance.MoneyApps
import com.lifora.core.model.finance.MoneyMessages
import com.lifora.core.model.finance.MoneySource
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Reads transaction notifications from the bank / mobile-money apps in [MoneyApps], so money that arrives while the
 * person is in another app (e.g. a bank transfer that lands in bKash) still reaches the Inbox — the case neither the
 * screen reader nor an unopened SMS catches. It runs only after the person grants notification access and leaves the
 * "Read transaction notifications" switch on; it reads only those apps' notifications, nothing else.
 */
class MoneyNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!MoneyCapture.isNotifEnabled(this)) return
        val pkg = sbn.packageName ?: return
        if (pkg !in MoneyApps.PACKAGE_NAMES) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val body = listOf(title, big.ifBlank { text }).filter { it.isNotBlank() }.joinToString(" ")
        if (body.isBlank()) return

        val m = MoneyMessages.parse(pkg, body) ?: return
        val app = applicationContext
        scope.launch {
            val entry = EntryPointAccessors.fromApplication(app, MoneyCaptureEntry::class.java)
            // The reconciler reconciles this with any SMS / screen capture of the same transaction.
            val res = runCatching { entry.moneyReconciler().ingest(m, body, MoneySource.NOTIFICATION) }.getOrNull()
            MoneyPopup.announce(app, m, res)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
