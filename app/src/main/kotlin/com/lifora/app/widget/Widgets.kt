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
        val date = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) + " · " + f.digits("$hd/$hm/$hy")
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
        /** Refreshes every Today and What's-coming widget (after the app changes data). */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            listOf(TodayWidget::class.java, AgendaWidget::class.java, BazarWidget::class.java, PrayerWidget::class.java).forEach { cls ->
                val ids = manager.getAppWidgetIds(ComponentName(context, cls))
                if (ids.isNotEmpty()) {
                    context.sendBroadcast(Intent(context, cls).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
                }
            }
        }
    }
}

/** Home-screen widget: the next things coming in the next 12 hours, from every section. Tap opens the timeline. */
@AndroidEntryPoint
class AgendaWidget : AppWidgetProvider() {
    @Inject lateinit var agenda: com.lifora.core.data.agenda.AgendaRepository
    @Inject lateinit var settings: com.lifora.core.data.settings.SettingsRepository

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = runCatching { build(context) }.getOrElse { RemoteViews(context.packageName, R.layout.widget_agenda) }
                views.setOnClickPendingIntent(R.id.w_root, quickIntent(context, "agenda"))
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun build(context: Context): RemoteViews {
        val now = System.currentTimeMillis()
        val f = AppFormatter.from(settings.settings.first(), context.resources.configuration.locales[0])
        val range = com.lifora.core.model.agenda.AgendaRange.H12
        val status = com.lifora.core.model.agenda.AgendaStatus.UPCOMING
        val (from, to) = com.lifora.core.model.agenda.Agenda.window(range, status, now)
        val all = agenda.observe(from, to, now).first()
        val coming = com.lifora.core.model.agenda.Agenda.select(all, status, from, to, emptySet(), hidePrayers = !agenda.showPrayers.value)
        val missed = all.count { it.status == com.lifora.core.model.agenda.AgendaStatus.MISSED && it.open }
        val time = java.time.format.DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        val zone = ZoneId.systemDefault()
        fun line(i: com.lifora.core.model.agenda.AgendaItem): String {
            val t = if (i.allDay) context.getString(R.string.w_agenda_all_day) else f.digits(java.time.Instant.ofEpochMilli(i.at).atZone(zone).toLocalTime().format(time))
            val title = when (i.kind) {
                com.lifora.core.model.agenda.AgendaKind.PRAYER, com.lifora.core.model.agenda.AgendaKind.JAMAAT ->
                    Prayer.entries.firstOrNull { it.name == i.ref2 }?.let { context.getString(prayerName(it)) }.orEmpty() +
                        if (i.kind == com.lifora.core.model.agenda.AgendaKind.JAMAAT) " · " + context.getString(R.string.w_agenda_jamaat) else ""
                else -> i.title
            }
            val money = i.amountMinor?.let { " · " + f.money(it, i.currency ?: com.lifora.core.model.Currencies.BASE_CODE) }.orEmpty()
            return "$t  ${emoji(i.kind)} $title$money"
        }
        val rows = listOf(R.id.w_a1, R.id.w_a2, R.id.w_a3, R.id.w_a4, R.id.w_a5)
        return RemoteViews(context.packageName, R.layout.widget_agenda).apply {
            setTextViewText(R.id.w_agenda_title, context.getString(R.string.w_agenda_title))
            setTextViewText(
                R.id.w_agenda_sub,
                context.getString(R.string.w_agenda_sub, f.number(coming.size.toLong())) + if (missed > 0) " · " + context.getString(R.string.w_agenda_missed, f.number(missed.toLong())) else "",
            )
            rows.forEachIndexed { n, id ->
                val i = coming.getOrNull(n)
                if (i == null && n == 0) {
                    setTextViewText(id, context.getString(R.string.w_agenda_empty))
                    setViewVisibility(id, android.view.View.VISIBLE)
                } else if (i == null) {
                    setViewVisibility(id, android.view.View.GONE)
                } else {
                    setTextViewText(id, line(i))
                    setViewVisibility(id, android.view.View.VISIBLE)
                }
            }
        }
    }

    private fun emoji(k: com.lifora.core.model.agenda.AgendaKind): String = when (k) {
        com.lifora.core.model.agenda.AgendaKind.MEDICINE -> "💊"
        com.lifora.core.model.agenda.AgendaKind.PRAYER, com.lifora.core.model.agenda.AgendaKind.JAMAAT -> "🕌"
        com.lifora.core.model.agenda.AgendaKind.CALL -> "📞"
        com.lifora.core.model.agenda.AgendaKind.DUE_IN, com.lifora.core.model.agenda.AgendaKind.BILL_INCOME, com.lifora.core.model.agenda.AgendaKind.RENT -> "💰"
        com.lifora.core.model.agenda.AgendaKind.DUE_OUT, com.lifora.core.model.agenda.AgendaKind.BILL -> "💸"
        com.lifora.core.model.agenda.AgendaKind.TASK -> "✅"
        com.lifora.core.model.agenda.AgendaKind.HABIT -> "🔥"
        com.lifora.core.model.agenda.AgendaKind.BAZAR -> "🛒"
        else -> "•"
    }

    private fun prayerName(p: Prayer): Int = when (p) {
        Prayer.FAJR -> com.lifora.core.data.R.string.prayer_fajr
        Prayer.SUNRISE -> com.lifora.core.data.R.string.prayer_sunrise
        Prayer.DHUHR -> com.lifora.core.data.R.string.prayer_dhuhr
        Prayer.ASR -> com.lifora.core.data.R.string.prayer_asr
        Prayer.MAGHRIB -> com.lifora.core.data.R.string.prayer_maghrib
        Prayer.ISHA -> com.lifora.core.data.R.string.prayer_isha
    }
}

/** Home-screen widget: the bazar list (how many things, the first few) and the trip under way. Tap opens Bazar. */
@AndroidEntryPoint
class BazarWidget : AppWidgetProvider() {
    @Inject lateinit var bazar: com.lifora.core.data.records.BazarRepository
    @Inject lateinit var settings: com.lifora.core.data.settings.SettingsRepository

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = runCatching { build(context) }.getOrElse { RemoteViews(context.packageName, R.layout.widget_bazar) }
                views.setOnClickPendingIntent(R.id.w_root, quickIntent(context, "bazar"))
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun build(context: Context): RemoteViews {
        val f = AppFormatter.from(settings.settings.first(), context.resources.configuration.locales[0])
        val list = bazar.list.first().filter { it.data.tripId == null }.sortedByDescending { it.data.urgent }
        val active = bazar.trips.first().filter { bazar.data(it).stage != com.lifora.core.model.records.Bazar.DONE }.maxByOrNull { it.updatedAt }
        val est = list.sumOf { it.data.expectedMinor }
        val rows = listOf(R.id.w_a1, R.id.w_a2, R.id.w_a3, R.id.w_a4, R.id.w_a5)
        return RemoteViews(context.packageName, R.layout.widget_bazar).apply {
            setTextViewText(R.id.w_bazar_title, "🛒 " + context.getString(R.string.w_bazar_title))
            setTextViewText(R.id.w_bazar_sub, context.getString(R.string.w_bazar_sub, f.number(list.size.toLong())) + (if (est > 0) " · ~" + f.money(est) else "") +
                (active?.let { " · " + context.getString(R.string.w_bazar_trip, it.title) } ?: ""))
            rows.forEachIndexed { n, id ->
                val e = list.getOrNull(n)
                when {
                    e == null && n == 0 -> { setTextViewText(id, context.getString(R.string.w_bazar_empty)); setViewVisibility(id, android.view.View.VISIBLE) }
                    e == null -> setViewVisibility(id, android.view.View.GONE)
                    else -> {
                        setTextViewText(id, (if (e.data.urgent) "❗ " else "• ") + e.name + " — " + f.digits((e.data.quantity + " " + e.data.unit).trim()))
                        setViewVisibility(id, android.view.View.VISIBLE)
                    }
                }
            }
        }
    }
}

/**
 * Home-screen widget: the next prayer with a live countdown, today's five times (the next one marked), the place and
 * the Hijri date; in Ramadan, Sehri ends and Iftar. Refreshed as each prayer time passes. Tap opens the Prayer page.
 */
@AndroidEntryPoint
class PrayerWidget : AppWidgetProvider() {
    private var nextAt: Long? = null
    @Inject lateinit var prayers: PrayerSettings
    @Inject lateinit var settings: com.lifora.core.data.settings.SettingsRepository

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val small = runCatching { build(context, table = false) }.getOrElse { RemoteViews(context.packageName, R.layout.widget_prayer) }
                val tall = runCatching { build(context, table = true) }.getOrElse { RemoteViews(context.packageName, R.layout.widget_prayer_table) }
                listOf(small, tall).forEach { it.setOnClickPendingIntent(R.id.w_root, quickIntent(context, "prayer")) }
                ids.forEach { id ->
                    val views = if (android.os.Build.VERSION.SDK_INT >= 31) {
                        // The launcher picks the one that fits: five columns when short, the full table when tall.
                        RemoteViews(mapOf(android.util.SizeF(180f, 100f) to small, android.util.SizeF(180f, TABLE_MIN_HEIGHT) to tall))
                    } else {
                        val h = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                        if (h >= TABLE_MIN_HEIGHT) tall else small
                    }
                    manager.updateAppWidget(id, views)
                }
                // Redraw just after the next prayer begins (the countdown then moves on to the one after).
                nextAt?.let { at ->
                    val again = Intent(context, PrayerWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                    val pi = PendingIntent.getBroadcast(context, 7311, again, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    runCatching { context.getSystemService(android.app.AlarmManager::class.java)?.setAndAllowWhileIdle(android.app.AlarmManager.RTC, at + 30_000, pi) }
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** Resized on Android 11 and below: draw again for the new size. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle?) {
        onUpdate(context, manager, intArrayOf(id))
    }

    /**
     * The widget: place and Hijri date, the next prayer with a live countdown, and for each of the five prayers when
     * its time starts, the azan and the jamaat ([table]: a table with a row per prayer; else five columns).
     */
    private suspend fun build(context: Context, table: Boolean): RemoteViews {
        val (views, at) = renderPrayerWidget(context, prayers, settings.settings.first(), LocalDateTime.now(ZoneId.systemDefault()), table)
        nextAt = at
        return views
    }

    private companion object {
        /** From this height (dp) the widget shows the full table. */
        const val TABLE_MIN_HEIGHT = 190f
    }
}

/** The prayer widget's views for [now], and when the next prayer starts (to redraw then). Also used by the tests. */
internal fun renderPrayerWidget(
    context: Context,
    prayers: PrayerSettings,
    userSettings: com.lifora.core.model.UserSettings,
    now: LocalDateTime,
    table: Boolean,
): Pair<RemoteViews, Long?> {
    val f = AppFormatter.from(userSettings, context.resources.configuration.locales[0])
    val zone = ZoneId.systemDefault()
    val today = now.toLocalDate()
    val c = prayers.config.value
    val times = prayers.times(today, c, zone)
    val next = listOf(today, today.plusDays(1)).flatMap { d -> prayers.times(d, c, zone).entries }
        .filter { it.key != Prayer.SUNRISE && it.value.isAfter(now) }.minByOrNull { it.value }
    val nextAt = next?.value?.atZone(zone)?.toInstant()?.toEpochMilli()
    fun t(d: LocalDateTime?) = d?.let { f.digits(it.toLocalTime().format(DateTimeFormatter.ofPattern("h:mm"))) } ?: "–"
    val (hd, hm, hy) = PrayerTimes.hijri(today, c.hijriOffset)
    val order = listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)
    // Start, azan and jamaat of each prayer today (Friday's Dhuhr is the Jumu'ah).
    val rows = order.mapNotNull { p ->
        val start = times[p] ?: return@mapNotNull null
        val azan = com.lifora.core.model.prayer.PrayerEvents.at(start, c.azan[p].orEmpty())
        val jamaat = com.lifora.core.model.prayer.PrayerEvents.at(start, c.jamaatSlot(p, today))
        Triple(p, start, azan to jamaat)
    }
    val friday = today.dayOfWeek == java.time.DayOfWeek.FRIDAY
    fun name(p: Prayer) = if (friday && p == Prayer.DHUHR) context.getString(R.string.w_pr_jumuah) else context.getString(prayerNameRes(p))
    val isNext: (Prayer) -> Boolean = { p -> next?.key == p && next.value.toLocalDate() == today }
    return RemoteViews(context.packageName, if (table) R.layout.widget_prayer_table else R.layout.widget_prayer).apply {
        fun prayerName(p: Prayer): Int = prayerNameRes(p)
        setTextViewText(R.id.w_pr_place, "🕌 " + c.place.name + " · " + f.digits("$hd/$hm/$hy"))
        if (next != null) {
            setTextViewText(R.id.w_pr_next, (if (friday && next.key == Prayer.DHUHR && next.value.toLocalDate() == today) context.getString(R.string.w_pr_jumuah) else context.getString(prayerName(next.key))) + "  " + t(next.value))
            val left = java.time.Duration.between(now, next.value).toMillis()
            // A live countdown, kept by the launcher without waking the app.
            setChronometer(R.id.w_pr_count, android.os.SystemClock.elapsedRealtime() + left, null, true)
            setChronometerCountDown(R.id.w_pr_count, true)
        }
        if (table) {
            setTextViewText(R.id.w_pt_h_start, context.getString(R.string.w_pr_col_start))
            setTextViewText(R.id.w_pt_h_azan, context.getString(R.string.w_pr_col_azan))
            setTextViewText(R.id.w_pt_h_jamaat, context.getString(R.string.w_pr_col_jamaat))
            val ids = listOf(
                arrayOf(R.id.w_pt_row_1, R.id.w_pt_1_name, R.id.w_pt_1_start, R.id.w_pt_1_azan, R.id.w_pt_1_jamaat),
                arrayOf(R.id.w_pt_row_2, R.id.w_pt_2_name, R.id.w_pt_2_start, R.id.w_pt_2_azan, R.id.w_pt_2_jamaat),
                arrayOf(R.id.w_pt_row_3, R.id.w_pt_3_name, R.id.w_pt_3_start, R.id.w_pt_3_azan, R.id.w_pt_3_jamaat),
                arrayOf(R.id.w_pt_row_4, R.id.w_pt_4_name, R.id.w_pt_4_start, R.id.w_pt_4_azan, R.id.w_pt_4_jamaat),
                arrayOf(R.id.w_pt_row_5, R.id.w_pt_5_name, R.id.w_pt_5_start, R.id.w_pt_5_azan, R.id.w_pt_5_jamaat),
            )
            rows.forEachIndexed { i, (p, start, aj) ->
                val (row, n, st, az, jm) = ids.getOrNull(i) ?: return@forEachIndexed
                val mark = isNext(p)
                setTextViewText(n, (if (mark) "▶ " else "") + name(p))
                setTextViewText(st, t(start))
                setTextViewText(az, t(aj.first))
                setTextViewText(jm, t(aj.second))
                setTextColor(n, if (mark) 0xFFFDE68A.toInt() else 0xFFFFFFFF.toInt())
                // The next prayer's row stands out.
                setInt(row, "setBackgroundResource", if (mark) R.drawable.widget_chip else 0)
            }
        } else {
            val cells = listOf(R.id.w_pr_1, R.id.w_pr_2, R.id.w_pr_3, R.id.w_pr_4, R.id.w_pr_5)
            val az = context.getString(R.string.w_pr_az_short)
            val jm = context.getString(R.string.w_pr_jm_short)
            rows.forEachIndexed { i, (p, start, aj) ->
                val id = cells.getOrNull(i) ?: return@forEachIndexed
                val mark = isNext(p)
                // Name, start time, then azan and jamaat a little smaller.
                val head = (if (mark) "▶ " else "") + name(p)
                val body = "\n" + t(start)
                val azan = "\n" + az + " " + t(aj.first)
                val jamaat = "\n" + jm + " " + t(aj.second)
                val text = android.text.SpannableString(head + body + azan + jamaat)
                val a = head.length + body.length
                text.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, head.length, 0)
                text.setSpan(android.text.style.RelativeSizeSpan(0.88f), a, text.length, 0)
                text.setSpan(android.text.style.ForegroundColorSpan(0xFFC7D2FE.toInt()), a, a + azan.length, 0)
                text.setSpan(android.text.style.ForegroundColorSpan(0xFFA7F3D0.toInt()), a + azan.length, text.length, 0)
                setTextViewText(id, text)
                setTextColor(id, if (mark) 0xFFFDE68A.toInt() else 0xFFFFFFFF.toInt())
            }
        }
        if (hm == 9) {
            val sehri = (if (now.isBefore(times.getValue(Prayer.FAJR))) times else prayers.times(today.plusDays(1), c, zone)).getValue(Prayer.FAJR)
            setTextViewText(R.id.w_pr_ramadan, context.getString(R.string.w_pr_ramadan, t(sehri), t(times.getValue(Prayer.MAGHRIB))))
            setViewVisibility(R.id.w_pr_ramadan, android.view.View.VISIBLE)
        } else {
            setViewVisibility(R.id.w_pr_ramadan, android.view.View.GONE)
        }
    } to nextAt
}

private fun prayerNameRes(p: Prayer): Int = when (p) {
    Prayer.FAJR -> com.lifora.core.data.R.string.prayer_fajr
    Prayer.SUNRISE -> com.lifora.core.data.R.string.prayer_sunrise
    Prayer.DHUHR -> com.lifora.core.data.R.string.prayer_dhuhr
    Prayer.ASR -> com.lifora.core.data.R.string.prayer_asr
    Prayer.MAGHRIB -> com.lifora.core.data.R.string.prayer_maghrib
    Prayer.ISHA -> com.lifora.core.data.R.string.prayer_isha
}
