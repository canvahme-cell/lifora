package com.lifora.core.data.reminders

import android.content.Context
import com.lifora.core.model.prayer.CalcMethod
import com.lifora.core.model.prayer.Madhab
import com.lifora.core.model.prayer.Place
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.PrayerTimes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** What the phone does around prayer times. */
enum class PhoneMode { OFF, VIBRATE, SILENT, DND }

data class PrayerConfig(
    val place: Place = PrayerTimes.CITIES.first(),
    val method: CalcMethod = CalcMethod.KARACHI,
    val madhab: Madhab = Madhab.HANAFI,
    val hijriOffset: Int = 0,
    val notify: Set<Prayer> = setOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA),
    val mode: PhoneMode = PhoneMode.OFF,
    val modeMinutes: Int = 20,
    val enabled: Boolean = false,
    /** Azan and jamaat per prayer: "+15" minutes after start, "13:30", or "" (not set). */
    val azan: Map<Prayer, String> = com.lifora.core.model.prayer.PrayerEvents.DEFAULT_AZAN,
    val jamaat: Map<Prayer, String> = com.lifora.core.model.prayer.PrayerEvents.DEFAULT_JAMAAT,
    /** How each moment rings: AlertStyle name, or "" = no reminder. */
    val atStart: String = "SOUND",
    val atAzan: String = "",
    val beforeJamaat: String = "",
    /** Minutes before the jamaat for its reminder. */
    val jamaatBefore: Int = 10,
    /** Other alarms that fall from 5 minutes before a jamaat to 15 after it ring after the prayer instead. */
    val holdForJamaat: Boolean = true,
    val holdBefore: Int = 5,
    val holdAfter: Int = 15,
    /** Follow the phone's location (GPS) instead of a chosen city. */
    val autoLocation: Boolean = false,
    /** When the location was last read, and how exact it was (metres). */
    val locatedAt: Long = 0,
    val accuracyM: Float = 0f,
)

/** Prayer settings (kept on the phone) and the times they give. */
@Singleton
class PrayerSettings @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("prayer", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(load())
    val config: StateFlow<PrayerConfig> = _config.asStateFlow()

    private fun load(): PrayerConfig = PrayerConfig(
        place = Place(prefs.getString("name", null) ?: "Dhaka", prefs.getFloat("lat", 23.8103f).toDouble(), prefs.getFloat("lng", 90.4125f).toDouble()),
        method = CalcMethod.entries.firstOrNull { it.name == prefs.getString("method", null) } ?: CalcMethod.KARACHI,
        madhab = Madhab.entries.firstOrNull { it.name == prefs.getString("madhab", null) } ?: Madhab.HANAFI,
        hijriOffset = prefs.getInt("hijri", 0),
        notify = prefs.getStringSet("notify", null)?.mapNotNull { n -> Prayer.entries.firstOrNull { it.name == n } }?.toSet()
            ?: PrayerConfig().notify,
        mode = PhoneMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: PhoneMode.OFF,
        modeMinutes = prefs.getInt("minutes", 20),
        enabled = prefs.getBoolean("enabled", false),
        azan = Prayer.entries.associateWith { p -> prefs.getString("azan_${p.name}", null) ?: com.lifora.core.model.prayer.PrayerEvents.DEFAULT_AZAN[p].orEmpty() },
        jamaat = Prayer.entries.associateWith { p -> prefs.getString("jamaat_${p.name}", null) ?: com.lifora.core.model.prayer.PrayerEvents.DEFAULT_JAMAAT[p].orEmpty() },
        atStart = prefs.getString("at_start", "SOUND").orEmpty(),
        atAzan = prefs.getString("at_azan", "").orEmpty(),
        beforeJamaat = prefs.getString("before_jamaat", "").orEmpty(),
        jamaatBefore = prefs.getInt("jamaat_before", 10),
        holdForJamaat = prefs.getBoolean("hold_jamaat", true),
        holdBefore = prefs.getInt("hold_before", 5),
        holdAfter = prefs.getInt("hold_after", 15),
        autoLocation = prefs.getBoolean("auto_loc", false),
        locatedAt = prefs.getLong("located_at", 0),
        accuracyM = prefs.getFloat("accuracy", 0f),
    )

    fun update(block: (PrayerConfig) -> PrayerConfig) {
        val c = block(_config.value)
        prefs.edit()
            .putString("name", c.place.name).putFloat("lat", c.place.lat.toFloat()).putFloat("lng", c.place.lng.toFloat())
            .putString("method", c.method.name).putString("madhab", c.madhab.name).putInt("hijri", c.hijriOffset)
            .putStringSet("notify", c.notify.map { it.name }.toSet()).putString("mode", c.mode.name).putInt("minutes", c.modeMinutes)
            .putBoolean("enabled", c.enabled)
            .putString("at_start", c.atStart).putString("at_azan", c.atAzan).putString("before_jamaat", c.beforeJamaat).putInt("jamaat_before", c.jamaatBefore)
            .putBoolean("auto_loc", c.autoLocation).putLong("located_at", c.locatedAt).putFloat("accuracy", c.accuracyM)
            .putBoolean("hold_jamaat", c.holdForJamaat).putInt("hold_before", c.holdBefore).putInt("hold_after", c.holdAfter)
            .also { e -> c.azan.forEach { (p, v) -> e.putString("azan_${p.name}", v) }; c.jamaat.forEach { (p, v) -> e.putString("jamaat_${p.name}", v) } }
            .apply()
        _config.value = c
    }

    /**
     * With automatic location on: reads where the phone is (at most every [maxAgeMs], or when [force]) and moves the
     * prayer place there. Returns true when the place changed (then reminders should be planned again).
     */
    suspend fun refreshLocation(force: Boolean = false, maxAgeMs: Long = 3 * 3_600_000L): Boolean {
        val c = _config.value
        if (!c.autoLocation && !force) return false
        if (!force && System.currentTimeMillis() - c.locatedAt < maxAgeMs) return false
        val fix = PrayerLocation.current(context) ?: return false
        val moved = PrayerLocation.km(c.place, fix.place) > 0.5 || c.place.name != fix.place.name
        update { it.copy(place = fix.place, autoLocation = true, locatedAt = System.currentTimeMillis(), accuracyM = fix.accuracyM) }
        return moved
    }

    fun times(date: LocalDate, c: PrayerConfig = _config.value, zone: ZoneId = ZoneId.systemDefault()): Map<Prayer, LocalDateTime> =
        PrayerTimes.forDay(date, c.place, zone, c.method, c.madhab)

    /**
     * When an alarm meant for [at] may ring: at once, or after the jamaat's quiet time if it falls inside one
     * (yesterday to the day after, so windows around midnight count).
     */
    fun heldUntil(at: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val c = _config.value
        if (!c.holdForJamaat) return at
        val t = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()
        val jamaats = (-1..1).flatMap { d ->
            times(t.toLocalDate().plusDays(d.toLong()), c, zone).filterKeys { it != Prayer.SUNRISE }
                .mapNotNull { (p, start) -> com.lifora.core.model.prayer.PrayerEvents.at(start, c.jamaat[p].orEmpty()) }
        }
        val held = com.lifora.core.model.prayer.PrayerEvents.heldUntil(t, com.lifora.core.model.prayer.PrayerEvents.quietWindows(jamaats, c.holdBefore, c.holdAfter))
        return if (held == t) at else held.atZone(zone).toInstant().toEpochMilli()
    }
}
