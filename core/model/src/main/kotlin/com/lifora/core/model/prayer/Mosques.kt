package com.lifora.core.model.prayer

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * A mosque you pray at (home, office, market…), with its own jamaat times, Jumu'ah time and how long it takes to
 * walk there. With its place saved, Lifora switches to the nearest one as you move.
 */
@Serializable
data class Mosque(
    val id: String,
    val name: String,
    val lat: Double? = null,
    val lng: Double? = null,
    /** Prayer name → "+15" (minutes after the time starts), "13:30" (fixed) or "" (use the main table). */
    val jamaat: Map<String, String> = emptyMap(),
    /** Friday: the khutbah and the Jumu'ah jamaat ("13:30"). */
    val khutbah: String = "",
    val jumuah: String = "",
    val walkMinutes: Int = 0,
)

object Mosques {
    /** The nearest mosque with a saved place within [maxKm] of (lat, lng), or null. */
    fun nearest(list: List<Mosque>, lat: Double, lng: Double, maxKm: Double = 1.0): Mosque? =
        list.filter { it.lat != null && it.lng != null }
            .map { it to km(lat, lng, it.lat!!, it.lng!!) }
            .filter { it.second <= maxKm }
            .minByOrNull { it.second }?.first

    /** The jamaat setting for a prayer on a day: Jumu'ah on Fridays, the mosque's own time, else the main table. */
    fun jamaatSlot(base: Map<Prayer, String>, mosque: Mosque?, baseJumuah: String, p: Prayer, date: LocalDate): String {
        if (p == Prayer.DHUHR && date.dayOfWeek == DayOfWeek.FRIDAY) {
            (mosque?.jumuah?.takeIf { it.isNotBlank() } ?: baseJumuah.takeIf { it.isNotBlank() })?.let { return it }
        }
        return mosque?.jamaat?.get(p.name)?.takeIf { it.isNotBlank() } ?: base[p].orEmpty()
    }

    fun km(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val h = Math.sin(dLat / 2).let { it * it } + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(h))
    }

    /**
     * Times when a prayer is disliked (makruh): from sunrise for 15 minutes, about 7 minutes before Dhuhr (the sun
     * at its height), and the last 15 minutes before Maghrib.
     */
    fun makruh(times: Map<Prayer, java.time.LocalDateTime>): List<Pair<java.time.LocalDateTime, java.time.LocalDateTime>> = listOfNotNull(
        times[Prayer.SUNRISE]?.let { it to it.plusMinutes(15) },
        times[Prayer.DHUHR]?.let { it.minusMinutes(7) to it },
        times[Prayer.MAGHRIB]?.let { it.minusMinutes(15) to it },
    )

    /**
     * Prayers not ticked on the days a person ticks prayers at all (from [days] back to yesterday), minus the
     * make-up (qaza) prayers already logged: what is left to make up, per prayer.
     */
    fun qazaLeft(ticked: Map<LocalDate, Set<String>>, madeUp: Map<String, Int>, today: LocalDate, days: Int = 30): Map<Prayer, Int> {
        val five = listOf(Prayer.FAJR, Prayer.DHUHR, Prayer.ASR, Prayer.MAGHRIB, Prayer.ISHA)
        val active = (1..days).map { today.minusDays(it.toLong()) }.filter { d -> ticked[d].orEmpty().isNotEmpty() }
        return five.associateWith { p -> (active.count { d -> p.name !in ticked[d].orEmpty() } - (madeUp[p.name] ?: 0)).coerceAtLeast(0) }
    }
}

/** A name the user gave to a spot ("Home — Mirpur 10"): used whenever the phone is within [radiusKm] of it. */
@Serializable
data class SavedSpot(val name: String, val lat: Double, val lng: Double, val radiusKm: Double = 0.3)

object SavedSpots {
    fun nameAt(list: List<SavedSpot>, lat: Double, lng: Double): String? =
        list.map { it to Mosques.km(lat, lng, it.lat, it.lng) }.filter { (s, d) -> d <= s.radiusKm }.minByOrNull { it.second }?.first?.name
}
