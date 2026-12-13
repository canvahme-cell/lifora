package com.lifora.core.data.accessibility

import android.content.Context
import org.json.JSONObject

/** A habit done by time in an app: "Quran app, 10 minutes" ticks the habit for the day. */
data class HabitApp(val pkg: String, val minutes: Int)

/** Time spent in each app on [day] (epoch day), in milliseconds, as the Accessibility service saw it. */
data class AppDay(val day: Long, val ms: Map<String, Long> = emptyMap())

/** The small rules of app time, pure and unit tested. */
object AppTimeRules {
    /** One stretch in an app counts at most this much (a phone left on without a window change). */
    const val MAX_SPAN = 60 * 60_000L

    /** [ms] more in [pkg]; a new day starts from nothing. */
    fun add(d: AppDay, today: Long, pkg: String, ms: Long): AppDay {
        val base = if (d.day != today) AppDay(today) else d
        if (pkg.isBlank() || ms <= 0) return base
        return base.copy(ms = base.ms + (pkg to ((base.ms[pkg] ?: 0L) + ms.coerceAtMost(MAX_SPAN))))
    }

    /** Habits whose app time today reached their minutes and that are not done yet. */
    fun due(links: Map<String, HabitApp>, d: AppDay, today: Long, done: Set<String>): List<String> =
        if (d.day != today) emptyList()
        else links.filter { (id, l) -> id !in done && l.minutes > 0 && (d.ms[l.pkg] ?: 0L) >= l.minutes * 60_000L }.keys.sorted()
}

/** Where the habit links and today's app time are kept (on the phone only). */
object AppTimeStore {
    private const val PREFS = "a11y_time"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun links(c: Context): Map<String, HabitApp> = runCatching {
        val o = JSONObject(p(c).getString("links", "{}") ?: "{}")
        o.keys().asSequence().associateWith { k -> o.getJSONObject(k).let { HabitApp(it.getString("pkg"), it.getInt("min")) } }
    }.getOrDefault(emptyMap())

    fun setLink(c: Context, habitId: String, link: HabitApp?) {
        val m = links(c).toMutableMap()
        if (link == null) m.remove(habitId) else m[habitId] = link
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, JSONObject().put("pkg", v.pkg).put("min", v.minutes)) }
        p(c).edit().putString("links", o.toString()).apply()
    }

    fun day(c: Context): AppDay = runCatching {
        val o = JSONObject(p(c).getString("day", "{}") ?: "{}")
        val ms = o.optJSONObject("ms")
        AppDay(o.optLong("day", 0), ms?.keys()?.asSequence()?.associateWith { ms.getLong(it) }.orEmpty())
    }.getOrDefault(AppDay(0))

    fun saveDay(c: Context, d: AppDay) {
        val ms = JSONObject().also { o -> d.ms.forEach { (k, v) -> o.put(k, v) } }
        p(c).edit().putString("day", JSONObject().put("day", d.day).put("ms", ms).toString()).apply()
    }

    /** Habits ticked by app time today (so a habit the user un-ticks is not ticked again). */
    fun ticked(c: Context, today: Long): Set<String> =
        if (p(c).getLong("ticked_day", 0) == today) p(c).getStringSet("ticked", emptySet()).orEmpty() else emptySet()

    fun markTicked(c: Context, today: Long, id: String) {
        p(c).edit().putLong("ticked_day", today).putStringSet("ticked", ticked(c, today) + id).apply()
    }
}
