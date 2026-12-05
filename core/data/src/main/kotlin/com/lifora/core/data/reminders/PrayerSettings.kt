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
    )

    fun update(block: (PrayerConfig) -> PrayerConfig) {
        val c = block(_config.value)
        prefs.edit()
            .putString("name", c.place.name).putFloat("lat", c.place.lat.toFloat()).putFloat("lng", c.place.lng.toFloat())
            .putString("method", c.method.name).putString("madhab", c.madhab.name).putInt("hijri", c.hijriOffset)
            .putStringSet("notify", c.notify.map { it.name }.toSet()).putString("mode", c.mode.name).putInt("minutes", c.modeMinutes)
            .putBoolean("enabled", c.enabled)
            .apply()
        _config.value = c
    }

    fun times(date: LocalDate, c: PrayerConfig = _config.value, zone: ZoneId = ZoneId.systemDefault()): Map<Prayer, LocalDateTime> =
        PrayerTimes.forDay(date, c.place, zone, c.method, c.madhab)
}
