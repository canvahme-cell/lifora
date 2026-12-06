package com.lifora.core.model.finance

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit

/** Zakat year (hawl) and Ramadan dates, using the Umm al-Qura Hijri calendar. Local moon sighting may differ by a day. */
object IslamicCalendar {
    /** One lunar year after the day savings reached nisab. */
    fun zakatDue(nisabReached: LocalDate): LocalDate = LocalDate.from(HijrahDate.from(nisabReached).plus(1, ChronoUnit.YEARS))

    /** The first day of the next Ramadan on or after [today] (today if Ramadan is going on). */
    fun ramadanStart(today: LocalDate): LocalDate {
        val h = HijrahDate.from(today)
        val month = h.get(ChronoField.MONTH_OF_YEAR)
        val year = h.get(ChronoField.YEAR)
        val start = HijrahDate.of(if (month > 9) year + 1 else year, 9, 1)
        return LocalDate.from(start)
    }

    fun inRamadan(today: LocalDate): Boolean = HijrahDate.from(today).get(ChronoField.MONTH_OF_YEAR) == 9
}
