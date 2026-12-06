package com.lifora.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.lifora.app.MainActivity
import com.lifora.app.R
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.reminders.PrayerSettings
import com.lifora.core.model.finance.Reports
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.PrayerTimes
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.TaskStatus
import com.lifora.core.ui.AppFormatter
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

/** Opens Lifora straight at one action (new expense, income, note, receipt scan). */
internal fun quickIntent(context: Context, what: String): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
        .setAction(QUICK_ACTION)
        .setData(Uri.parse("lifora://quick/$what"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    return PendingIntent.getActivity(context, what.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

const val QUICK_ACTION = "com.lifora.app.QUICK"

/** Home-screen buttons: Expense, Income, Note, Scan. */
class QuickAddWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick).apply {
            setOnClickPendingIntent(R.id.w_expense, quickIntent(context, "expense"))
            setOnClickPendingIntent(R.id.w_income, quickIntent(context, "income"))
            setOnClickPendingIntent(
                R.id.w_note,
                PendingIntent.getActivity(
                    context, 31, Intent(context, com.lifora.app.QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            setOnClickPendingIntent(R.id.w_scan, quickIntent(context, "scan"))
        }
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}

/** One big microphone: speak "চা ৫০ টাকা" or "কাল ১০টায় ডাক্তার" and Lifora files it. */
class VoiceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_voice).apply {
            setOnClickPendingIntent(
                R.id.w_voice,
                PendingIntent.getActivity(
                    context, 32,
                    Intent(context, com.lifora.app.QuickCaptureActivity::class.java).setAction(com.lifora.app.VOICE_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        ids.forEach { manager.updateAppWidget(it, views) }
    }
}

/** Today at a glance: date and Hijri date, money spent today, tasks due, the next prayer. */
@AndroidEntryPoint
class TodayWidget : AppWidgetProvider() {
    @Inject lateinit var txns: TransactionRepository
    @Inject lateinit var finance: FinanceRepository
    @Inject lateinit var records: RecordRepository
    @Inject lateinit var prayers: PrayerSettings
    @Inject lateinit var settings: com.lifora.core.data.settings.SettingsRepository
    @Inject lateinit var planning: com.lifora.core.data.finance.PlanningRepository

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = runCatching { build(context) }.getOrElse { RemoteViews(context.packageName, R.layout.widget_today) }
                views.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun build(context: Context): RemoteViews {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val cat = finance.catalog.first()
        val spent = Reports.summary(txns.observeRange(start, end).first()) { cat.toBase(it.amountMinor, it.currency) ?: 0 }.expenseMinor
        val f = AppFormatter.from(settings.settings.first(), context.resources.configuration.locales[0])
        val open = records.observeKind(RecordKind.TASK).first().filter { it.status != TaskStatus.DONE.name && it.doneAt == null && (it.dueAt ?: Long.MAX_VALUE) < end }
        val tasks = open.size
        val next = open.minByOrNull { it.dueAt ?: Long.MAX_VALUE }
        // What can still be spent today: the overall monthly budget left, shared over the days left.
        val budgetLine = runCatching {
            val overall = planning.budgets.first().filter { it.categoryId == null && it.businessUnitId == null }
            if (overall.isEmpty()) return@runCatching ""
            val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val month = txns.observeRange(monthStart, Long.MAX_VALUE).first()
            val left = overall.sumOf { b -> b.amountMinor - com.lifora.core.data.finance.BudgetMath.spent(b, month, { cat.topCategoryOf(it) }) { cat.toBase(it.amountMinor, it.currency) ?: 0 } }
            val days = (today.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
            context.getString(R.string.w_budget_today, f.money((left / days).coerceAtLeast(0)))
        }.getOrDefault("")
        val (hd, hm, hy) = PrayerTimes.hijri(today)
        val date = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) + " · " + f.number(hd.toLong()) + "/" + f.number(hm.toLong()) + "/" + f.number(hy.toLong())
        val prayerLine = runCatching {
            val c = prayers.config.value
            val now = LocalDateTime.now(zone)
            val next = listOf(today, today.plusDays(1)).flatMap { d -> prayers.times(d, c, zone).entries }
                .filter { it.key != Prayer.SUNRISE && it.value.isAfter(now) }
                .minByOrNull { it.value }
            next?.let { context.getString(R.string.w_next_prayer, context.getString(prayerName(it.key)), it.value.toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) }
        }.getOrNull().orEmpty()
        return RemoteViews(context.packageName, R.layout.widget_today).apply {
            setTextViewText(R.id.w_date, date)
            setTextViewText(R.id.w_spent, context.getString(R.string.w_spent_today, f.money(spent)))
            setTextViewText(R.id.w_tasks, context.getString(R.string.w_tasks_due, f.number(tasks.toLong())))
            setTextViewText(R.id.w_prayer, prayerLine)
            setTextViewText(R.id.w_budget, budgetLine)
            setViewVisibility(R.id.w_budget, if (budgetLine.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE)
            if (next != null) {
                setTextViewText(R.id.w_next_task, "→ " + next.title)
                setViewVisibility(R.id.w_task_done, android.view.View.VISIBLE)
                // ✓ marks it done right from the home screen.
                val done = Intent(context, com.lifora.core.data.reminders.ReminderReceiver::class.java)
                    .setAction(com.lifora.core.data.reminders.ReminderScheduler.ACTION_DONE)
                    .putExtra(com.lifora.core.data.reminders.ReminderScheduler.EXTRA_KEY, "task:${next.id}")
                    .putExtra(com.lifora.core.data.reminders.ReminderScheduler.EXTRA_ID, ("task:${next.id}").hashCode())
                setOnClickPendingIntent(R.id.w_task_done, PendingIntent.getBroadcast(context, 77, done, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            } else {
                setTextViewText(R.id.w_next_task, context.getString(R.string.w_no_task))
                setViewVisibility(R.id.w_task_done, android.view.View.GONE)
            }
        }
    }

    private fun prayerName(p: Prayer): Int = when (p) {
        Prayer.FAJR -> com.lifora.core.data.R.string.prayer_fajr
        Prayer.SUNRISE -> com.lifora.core.data.R.string.prayer_sunrise
        Prayer.DHUHR -> com.lifora.core.data.R.string.prayer_dhuhr
        Prayer.ASR -> com.lifora.core.data.R.string.prayer_asr
        Prayer.MAGHRIB -> com.lifora.core.data.R.string.prayer_maghrib
        Prayer.ISHA -> com.lifora.core.data.R.string.prayer_isha
    }

    companion object {
        /** Refreshes every Today widget (after the app changes data). */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(Intent(context, TodayWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
