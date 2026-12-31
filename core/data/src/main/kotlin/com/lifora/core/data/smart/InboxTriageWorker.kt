package com.lifora.core.data.smart

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifora.core.common.ApplicationScope
import com.lifora.core.data.R
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.data.lock.AppLockManager
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.notify.NotifyType
import com.lifora.core.model.smart.SmartKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Evening Inbox check: "3 items waiting" with what each would become, and buttons to add the sure ones or open the
 * Inbox, without opening Lifora. On the lock screen only the count shows.
 */
@HiltWorker
class InboxTriageWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val inbox: InboxRepository,
    private val smart: SmartInboxRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!NotificationCenter.prefs(context).enabled(NotifyType.INBOX_TRIAGE)) return Result.success()
        notifyNow(context, inbox, smart)
        return Result.success()
    }

    companion object {
        const val ID = 7710
        const val ACTION_ADD_SURE = "com.lifora.TRIAGE_ADD_SURE"

        suspend fun notifyNow(context: Context, inbox: InboxRepository, smart: SmartInboxRepository) {
            val items = inbox.items.first()
            if (items.isEmpty()) return
            val proposals = items.take(6).map { it to smart.analyze(it.text) }
            val sure = items.count { smart.analyze(it.text).let { p -> p.confident && p.kind != SmartKind.TRANSFER && com.lifora.core.model.records.LinkTools.onlyLink(it.text) == null } }
            val title = context.getString(R.string.tr_title, items.size)
            val style = NotificationCompat.InboxStyle()
            proposals.forEach { (item, p) ->
                val money = p.amountMinor?.let { " · ৳" + BigDecimal.valueOf(it).movePointLeft(2).stripTrailingZeros().toPlainString() }.orEmpty()
                style.addLine(item.text.lineSequence().first().take(40) + (if (p.undecided) "" else " → " + kindName(context, p.kind) + money))
            }
            val b = NotificationCenter.builder(context, NotifyType.INBOX_TRIAGE).setContentTitle(title).setStyle(style)
                .setContentText(context.getString(R.string.tr_text))
                .setPublicVersion(
                    NotificationCenter.builder(context, NotifyType.INBOX_TRIAGE).setContentTitle(title).build(),
                )
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.setAction("com.lifora.app.QUICK")
                ?.setData(android.net.Uri.parse("lifora://quick/inbox"))
            open?.let { b.addAction(0, context.getString(R.string.tr_open), PendingIntent.getActivity(context, 7711, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) }
            if (sure > 0) {
                b.addAction(
                    0, context.getString(R.string.tr_add_sure, sure),
                    PendingIntent.getBroadcast(context, 7712, Intent(context, TriageReceiver::class.java).setAction(ACTION_ADD_SURE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            }
            NotificationCenter.post(context, NotifyType.INBOX_TRIAGE, ID, b)
        }

        fun kindName(c: Context, k: SmartKind) = c.getString(
            when (k) {
                SmartKind.TASK -> R.string.tr_k_task
                SmartKind.NOTE -> R.string.tr_k_note
                SmartKind.IDEA -> R.string.tr_k_idea
                SmartKind.PROJECT -> R.string.tr_k_project
                SmartKind.EXPENSE -> R.string.tr_k_expense
                SmartKind.INCOME -> R.string.tr_k_income
                SmartKind.TRANSFER -> R.string.tr_k_transfer
                SmartKind.LEND -> R.string.tr_k_lend
                SmartKind.BORROW -> R.string.tr_k_borrow
                SmartKind.SECRET -> R.string.tr_k_secret
                SmartKind.SHOPPING -> R.string.tr_k_shopping
                SmartKind.PHONE_LOCK -> R.string.pl_kind
            },
        )

        fun schedule(context: Context, replace: Boolean = false) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(NotificationCenter.prefs(context).triageAt)
            if (!next.isAfter(now)) next = next.plusDays(1)
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "lifora_inbox_triage", if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<InboxTriageWorker>(1, TimeUnit.DAYS).setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES).build(),
            )
        }
    }
}

/** "Add the sure ones" from the evening notification. When Lifora is locked it opens the app instead. */
@AndroidEntryPoint
class TriageReceiver : BroadcastReceiver() {
    @Inject lateinit var inbox: InboxRepository
    @Inject lateinit var smart: SmartInboxRepository
    @Inject lateinit var lock: AppLockManager

    @Inject
    @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != InboxTriageWorker.ACTION_ADD_SURE) return
        val done = goAsync()
        scope.launch {
            try {
                if (lock.lockActive.value) {
                    context.packageManager.getLaunchIntentForPackage(context.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
                    return@launch
                }
                var n = 0
                inbox.items.first().forEach { item ->
                    val p = smart.analyze(item.text)
                    if (p.confident && p.kind != SmartKind.TRANSFER && com.lifora.core.model.records.LinkTools.onlyLink(item.text) == null && smart.accept(item, p, corrected = false) == AcceptResult.SAVED) n++
                }
                NotificationManagerCompat.from(context).cancel(InboxTriageWorker.ID)
                if (n > 0) {
                    NotificationCenter.post(
                        context, NotifyType.INBOX_TRIAGE, InboxTriageWorker.ID + 1,
                        NotificationCenter.builder(context, NotifyType.INBOX_TRIAGE).setContentTitle(context.getString(R.string.tr_added, n)).setTimeoutAfter(8_000),
                    )
                }
                InboxTriageWorker.notifyNow(context, inbox, smart)
            } finally {
                done.finish()
            }
        }
    }
}
