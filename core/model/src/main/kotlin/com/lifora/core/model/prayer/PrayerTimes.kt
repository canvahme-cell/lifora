package com.lifora.core.model.prayer

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

enum class Prayer { FAJR, SUNRISE, DHUHR, ASR, MAGHRIB, ISHA }

/** Calculation method: Fajr and Isha sun angles (or Isha minutes after Maghrib). */
enum class CalcMethod(val fajr: Double, val isha: Double, val ishaMinutes: Int = 0) {
    KARACHI(18.0, 18.0), // University of Islamic Sciences, Karachi — used in Bangladesh
    MWL(18.0, 17.0),
    ISNA(15.0, 15.0),
    EGYPT(19.5, 17.5),
    MAKKAH(18.5, 0.0, 90),
}

enum class Madhab(val asrFactor: Int) { HANAFI(2), SHAFI(1) }

data class Place(val name: String, val lat: Double, val lng: Double)

/** Prayer times with the standard astronomical formulas (as in PrayTimes). All math in degrees. */
object PrayerTimes {
    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun dsin(d: Double) = sin(rad(d))
    private fun dcos(d: Double) = cos(rad(d))
    private fun dtan(d: Double) = tan(rad(d))
    private fun darcsin(x: Double) = deg(asin(x))
    private fun darccos(x: Double) = deg(acos(x.coerceIn(-1.0, 1.0)))
    private fun darctan2(y: Double, x: Double) = deg(atan2(y, x))
    private fun darccot(x: Double) = deg(atan(1 / x))
    private fun fix(a: Double, b: Double) = (a - b * floor(a / b)).let { if (it < 0) it + b else it }

    private fun julian(d: LocalDate): Double {
        var y = d.year
        var m = d.monthValue
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + d.dayOfMonth + b - 1524.5
    }

    /** Declination and equation of time for julian day [jd]. */
    private fun sun(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fix(357.529 + 0.98560028 * d, 360.0)
        val q = fix(280.459 + 0.98564736 * d, 360.0)
        val l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360.0)
        val e = 23.439 - 0.00000036 * d
        val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15
        val eqt = q / 15 - fix(ra, 24.0)
        val decl = darcsin(dsin(e) * dsin(l))
        return decl to eqt
    }

    /** Times for [date] at [place], as local date-times in [zone]. Isha with a fixed delay when the method says so. */
    fun forDay(date: LocalDate, place: Place, zone: ZoneId, method: CalcMethod = CalcMethod.KARACHI, madhab: Madhab = Madhab.HANAFI): Map<Prayer, LocalDateTime> {
        val jd = julian(date) - place.lng / (15 * 24)
        fun midDay(t: Double) = fix(12 - sun(jd + t).second, 24.0)
        fun angleTime(angle: Double, t: Double, ccw: Boolean): Double {
            val decl = sun(jd + t).first
            val noon = midDay(t)
            val tt = darccos((-dsin(angle) - dsin(decl) * dsin(place.lat)) / (dcos(decl) * dcos(place.lat))) / 15
            return noon + if (ccw) -tt else tt
        }
        fun asr(factor: Int, t: Double): Double {
            val decl = sun(jd + t).first
            val angle = -darccot(factor + dtan(abs(place.lat - decl)))
            return angleTime(angle, t, false)
        }
        val fajr = angleTime(method.fajr, 5 / 24.0, true)
        val sunrise = angleTime(0.833, 6 / 24.0, true)
        val dhuhr = midDay(12 / 24.0)
        val asrT = asr(madhab.asrFactor, 13 / 24.0)
        val maghrib = angleTime(0.833, 18 / 24.0, false)
        val isha = if (method.ishaMinutes > 0) maghrib + method.ishaMinutes / 60.0 else angleTime(method.isha, 18 / 24.0, false)
        val offset = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0 - place.lng / 15
        fun at(h: Double, extraMin: Int = 0): LocalDateTime {
            val total = ((h + offset) * 60).let { Math.round(it).toInt() } + extraMin
            return date.atStartOfDay().plusMinutes(total.toLong())
        }
        return linkedMapOf(
            Prayer.FAJR to at(fajr), Prayer.SUNRISE to at(sunrise), Prayer.DHUHR to at(dhuhr, 1),
            Prayer.ASR to at(asrT), Prayer.MAGHRIB to at(maghrib), Prayer.ISHA to at(isha),
        )
    }

    /** Hijri date (Umm al-Qura), shifted by [offsetDays] to follow the local moon sighting. */
    fun hijri(date: LocalDate, offsetDays: Int = 0): Triple<Int, Int, Int> {
        val h = HijrahDate.from(date.plusDays(offsetDays.toLong()))
        return Triple(h.get(ChronoField.DAY_OF_MONTH), h.get(ChronoField.MONTH_OF_YEAR), h.get(ChronoField.YEAR))
    }

    val CITIES = listOf(
        Place("Dhaka", 23.8103, 90.4125), Place("Chattogram", 22.3569, 91.7832), Place("Khulna", 22.8456, 89.5403),
        Place("Rajshahi", 24.3745, 88.6042), Place("Sylhet", 24.8949, 91.8687), Place("Barishal", 22.7010, 90.3535),
        Place("Rangpur", 25.7439, 89.2752), Place("Mymensingh", 24.7471, 90.4203), Place("Cumilla", 23.4607, 91.1809),
        Place("Narayanganj", 23.6238, 90.5000), Place("Gazipur", 23.9999, 90.4203), Place("Bogura", 24.8465, 89.3773),
        Place("Cox's Bazar", 21.4272, 92.0058), Place("Jashore", 23.1664, 89.2081), Place("Dinajpur", 25.6217, 88.6355),
        Place("Kushtia", 23.9013, 89.1205), Place("Noakhali", 22.8696, 91.0995), Place("Feni", 23.0159, 91.3976),
        Place("Pabna", 24.0064, 89.2372), Place("Tangail", 24.2513, 89.9167), Place("Faridpur", 23.6070, 89.8429),
        Place("Satkhira", 22.7185, 89.0705), Place("Bagerhat", 22.6516, 89.7859), Place("Chandpur", 23.2333, 90.6713),
        Place("Brahmanbaria", 23.9571, 91.1119), Place("Habiganj", 24.3840, 91.4169), Place("Moulvibazar", 24.4829, 91.7774),
        Place("Sunamganj", 25.0715, 91.3992), Place("Jamalpur", 24.9375, 89.9378), Place("Kishoreganj", 24.4449, 90.7766),
        Place("Netrokona", 24.8835, 90.7279), Place("Sherpur", 25.0205, 90.0153), Place("Bhola", 22.6859, 90.6482),
        Place("Patuakhali", 22.3596, 90.3299), Place("Pirojpur", 22.5841, 89.9720), Place("Natore", 24.4206, 89.0003),
        Place("Naogaon", 24.7936, 88.9318), Place("Chapainawabganj", 24.5965, 88.2776), Place("Sirajganj", 24.4534, 89.7007),
        Place("Thakurgaon", 26.0337, 88.4617), Place("Panchagarh", 26.3411, 88.5541), Place("Kurigram", 25.8072, 89.6295),
        Place("Lalmonirhat", 25.9923, 89.2847), Place("Nilphamari", 25.9317, 88.8560), Place("Gaibandha", 25.3288, 89.5281),
        Place("Joypurhat", 25.0968, 89.0227), Place("Rangamati", 22.6533, 92.1789), Place("Bandarban", 22.1953, 92.2184),
        Place("Khagrachhari", 23.1193, 91.9847), Place("Lakshmipur", 22.9425, 90.8412), Place("Madaripur", 23.1641, 90.1897),
        Place("Gopalganj", 23.0050, 89.8266), Place("Shariatpur", 23.2423, 90.4348), Place("Rajbari", 23.7574, 89.6445),
        Place("Manikganj", 23.8617, 90.0003), Place("Munshiganj", 23.5422, 90.5305), Place("Narsingdi", 23.9322, 90.7151),
        Place("Magura", 23.4855, 89.4198), Place("Jhenaidah", 23.5450, 89.1726), Place("Narail", 23.1725, 89.5126),
        Place("Chuadanga", 23.6402, 88.8418), Place("Meherpur", 23.7622, 88.6318), Place("Jhalokati", 22.6406, 90.1987),
        Place("Barguna", 22.0953, 90.1121),
    )
}
