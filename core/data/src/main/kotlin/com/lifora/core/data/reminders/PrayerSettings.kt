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
    /** Without a jamaat time: the phone stays quiet this long from the prayer's start. */
    val modeMinutes: Int = 20,
    /** With a jamaat time: quiet from this many minutes before the jamaat to [modeAfter] minutes after it. */
    val modeBefore: Int = 10,
    val modeAfter: Int = 20,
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
    /** Other mosques with their own times; [mosqueId] is the one used now (null = the main table above). */
    val mosques: List<com.lifora.core.model.prayer.Mosque> = emptyList(),
    val mosqueId: String? = null,
    /** Switch to the nearest saved mosque when the location changes. */
    val autoMosque: Boolean = true,
    /** Friday at the main mosque: khutbah and Jumu'ah jamaat ("13:30"; "" = like any Dhuhr). */
    val khutbah: String = "",
    val jumuah: String = "13:30",
    /** Minutes to walk to the main mosque; with [atLeave] set, a "time to leave" reminder before each jamaat. */
    val walkMinutes: Int = 0,
    val atLeave: String = "",
    /** Ramadan reminders: AUTO (in the Hijri month), ON or OFF; before Sehri ends and at Iftar. */
    val ramadan: String = "AUTO",
    val atSehri: String = "SOUND",
    val sehriBefore: Int = 30,
    val atIftar: String = "SOUND",
    /** The exact address of the place, as found for the location (street, area, city). */
    val address: String = "",
    /** Names given to spots by the user; used instead of the looked-up name when the phone is there. */
    val savedSpots: List<com.lifora.core.model.prayer.SavedSpot> = emptyList(),
) {
    val activeMosque: com.lifora.core.model.prayer.Mosque? get() = mosques.firstOrNull { it.id == mosqueId }

    /** The jamaat setting for [p] on [date]: Jumu'ah on Friday, the active mosque's own time, else the main table. */
    fun jamaatSlot(p: Prayer, date: LocalDate): String =
        com.lifora.core.model.prayer.Mosques.jamaatSlot(jamaat, activeMosque, activeMosque?.let { "" } ?: jumuah, p, date)

    /** Minutes to walk to the mosque used now. */
    val walk: Int get() = activeMosque?.walkMinutes ?: walkMinutes

    fun isRamadan(date: LocalDate): Boolean = when (ramadan) {
        "ON" -> true
        "OFF" -> false
        else -> com.lifora.core.model.prayer.PrayerTimes.hijri(date, hijriOffset).second == 9
    }
}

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
        modeBefore = prefs.getInt("mode_before", 10),
        modeAfter = prefs.getInt("mode_after", 20),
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
        mosques = prefs.getString("mosques", null)?.let { j ->
            runCatching { com.lifora.core.model.records.RecordJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(com.lifora.core.model.prayer.Mosque.serializer()), j) }.getOrNull()
        }.orEmpty(),
        mosqueId = prefs.getString("mosque_id", null),
        autoMosque = prefs.getBoolean("auto_mosque", true),
        khutbah = prefs.getString("khutbah", "").orEmpty(),
        jumuah = prefs.getString("jumuah", "13:30").orEmpty(),
        walkMinutes = prefs.getInt("walk", 0),
        atLeave = prefs.getString("at_leave", "").orEmpty(),
        ramadan = prefs.getString("ramadan", "AUTO").orEmpty(),
        atSehri = prefs.getString("at_sehri", "SOUND").orEmpty(),
        sehriBefore = prefs.getInt("sehri_before", 30),
        atIftar = prefs.getString("at_iftar", "SOUND").orEmpty(),
        address = prefs.getString("address", "").orEmpty(),
        savedSpots = prefs.getString("spots", null)?.let { j ->
            runCatching { com.lifora.core.model.records.RecordJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(com.lifora.core.model.prayer.SavedSpot.serializer()), j) }.getOrNull()
        }.orEmpty(),
    )

    fun update(block: (PrayerConfig) -> PrayerConfig) {
        val c = block(_config.value)
        prefs.edit()
            .putString("name", c.place.name).putFloat("lat", c.place.lat.toFloat()).putFloat("lng", c.place.lng.toFloat())
            .putString("method", c.method.name).putString("madhab", c.madhab.name).putInt("hijri", c.hijriOffset)
            .putStringSet("notify", c.notify.map { it.name }.toSet()).putString("mode", c.mode.name).putInt("minutes", c.modeMinutes)
            .putInt("mode_before", c.modeBefore).putInt("mode_after", c.modeAfter)
            .putBoolean("enabled", c.enabled)
            .putString("at_start", c.atStart).putString("at_azan", c.atAzan).putString("before_jamaat", c.beforeJamaat).putInt("jamaat_before", c.jamaatBefore)
            .putBoolean("auto_loc", c.autoLocation).putLong("located_at", c.locatedAt).putFloat("accuracy", c.accuracyM)
            .putBoolean("hold_jamaat", c.holdForJamaat).putInt("hold_before", c.holdBefore).putInt("hold_after", c.holdAfter)
            .putString("mosques", com.lifora.core.model.records.RecordJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(com.lifora.core.model.prayer.Mosque.serializer()), c.mosques))
            .putString("mosque_id", c.mosqueId).putBoolean("auto_mosque", c.autoMosque).putString("khutbah", c.khutbah).putString("jumuah", c.jumuah)
            .putInt("walk", c.walkMinutes).putString("at_leave", c.atLeave).putString("ramadan", c.ramadan).putString("at_sehri", c.atSehri)
            .putInt("sehri_before", c.sehriBefore).putString("at_iftar", c.atIftar).putString("address", c.address)
            .putString("spots", com.lifora.core.model.records.RecordJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(com.lifora.core.model.prayer.SavedSpot.serializer()), c.savedSpots))
            .also { e -> c.azan.forEach { (p, v) -> e.putString("azan_${p.name}", v) }; c.jamaat.forEach { (p, v) -> e.putString("jamaat_${p.name}", v) } }
            .apply()
        _config.value = c
        // The prayer widget and the What's-coming widget show these times: redraw them now.
        refreshTodayWidget(context)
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
        val moved = PrayerLocation.km(c.place, fix.place) > 0.5
        // At a saved mosque (within a kilometre): use its times; away from all of them: the main table.
        val near = if (c.autoMosque && c.mosques.isNotEmpty()) com.lifora.core.model.prayer.Mosques.nearest(c.mosques, fix.place.lat, fix.place.lng)?.id else c.mosqueId
        // A name the user gave this spot ("Home") wins over the looked-up one.
        val named = com.lifora.core.model.prayer.SavedSpots.nameAt(c.savedSpots, fix.place.lat, fix.place.lng)
        update {
            it.copy(
                place = named?.let { n -> fix.place.copy(name = n) } ?: fix.place, address = fix.address.ifBlank { it.address },
                autoLocation = true, locatedAt = System.currentTimeMillis(), accuracyM = fix.accuracyM, mosqueId = near,
            )
        }
        return moved || near != c.mosqueId
    }

    /** Gives the current spot a name of the user's own ("Home", "Office"); kept for this spot from now on. */
    fun nameThisSpot(name: String) {
        val c = _config.value
        val n = name.trim()
        if (n.isEmpty()) return
        val spots = c.savedSpots.filter { com.lifora.core.model.prayer.Mosques.km(it.lat, it.lng, c.place.lat, c.place.lng) > it.radiusKm } +
            com.lifora.core.model.prayer.SavedSpot(n, c.place.lat, c.place.lng)
        update { it.copy(place = it.place.copy(name = n), savedSpots = spots) }
    }

    /** Looks the exact name of the current spot up again (after turning online names on or off). */
    suspend fun refreshName() {
        val c = _config.value
        val spot = PrayerLocation.spot(context, c.place.lat, c.place.lng)
        val named = com.lifora.core.model.prayer.SavedSpots.nameAt(c.savedSpots, c.place.lat, c.place.lng)
        update { it.copy(place = it.place.copy(name = named ?: spot.name), address = spot.address) }
    }

    fun times(date: LocalDate, c: PrayerConfig = _config.value, zone: ZoneId = ZoneId.systemDefault()): Map<Prayer, LocalDateTime> =
        PrayerTimes.forDay(date, c.place, zone, c.method, c.madhab)

    /**
     * When an alarm meant for [at] may ring: at once, or after the prayer's quiet time if it falls inside one
     * (yesterday to the day after, so windows around midnight count). With the phone mode on, the quiet time is the
     * phone mode's own window, so alarms and the phone's ringer follow one schedule.
     */
    fun heldUntil(at: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val c = _config.value
        if (!c.holdForJamaat) return at
        val t = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime()
        val windows = if (c.enabled && c.mode != PhoneMode.OFF) {
            modeWindows(t.toLocalDate().minusDays(1), t.toLocalDate().plusDays(1), c, zone).map { it.start..it.end }
        } else {
            val jamaats = (-1..1).flatMap { d ->
                times(t.toLocalDate().plusDays(d.toLong()), c, zone).filterKeys { it != Prayer.SUNRISE }
                    .mapNotNull { (p, start) -> com.lifora.core.model.prayer.PrayerEvents.at(start, c.jamaatSlot(p, start.toLocalDate())) }
            }
            com.lifora.core.model.prayer.PrayerEvents.quietWindows(jamaats, c.holdBefore, c.holdAfter)
        }
        val held = com.lifora.core.model.prayer.PrayerEvents.heldUntil(t, windows)
        return if (held == t) at else held.atZone(zone).toInstant().toEpochMilli()
    }

    /** The phone-mode windows of the days [from]..[to] (joined where they overlap, also across midnight). */
    fun modeWindows(from: LocalDate, to: LocalDate, c: PrayerConfig = _config.value, zone: ZoneId = ZoneId.systemDefault()): List<com.lifora.core.model.prayer.ModeWindow> {
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        return com.lifora.core.model.prayer.PhoneModeWindows.merge(
            days.flatMap { d ->
                val starts = times(d, c, zone)
                val jamaats = starts.mapValues { (p, start) -> com.lifora.core.model.prayer.PrayerEvents.at(start, c.jamaatSlot(p, d)) }
                com.lifora.core.model.prayer.PhoneModeWindows.forDay(d, starts, jamaats, c.modeBefore, c.modeAfter, c.modeMinutes)
            },
        )
    }
}
