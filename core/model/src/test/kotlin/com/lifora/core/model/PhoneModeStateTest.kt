package com.lifora.core.model

import com.lifora.core.model.prayer.ModePhase
import com.lifora.core.model.prayer.ModeRecord
import com.lifora.core.model.prayer.ModeSpan
import com.lifora.core.model.prayer.PhoneModeState
import com.lifora.core.model.prayer.PhoneModeState.Action
import com.lifora.core.model.prayer.PhoneModeWindows
import com.lifora.core.model.prayer.Prayer
import com.lifora.core.model.prayer.QuietLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class PhoneModeStateTest {
    private val min = 60_000L
    private val start = 1_000_000_000_000L
    private val isha = ModeSpan("ISHA:2026-12-13", start, start + 30 * min)

    /** Runs the rules like the app does: decide, act, record, until nothing is left to do. */
    private fun run(now: Long, windows: List<ModeSpan>, stored: List<ModeRecord>, current: QuietLevel, chosen: QuietLevel = QuietLevel.SILENT, on: Boolean = true, ok: Boolean = true): Pair<List<ModeRecord>, List<Action>> {
        var s = stored
        val done = ArrayList<Action>()
        var level = current
        repeat(4) {
            val a = PhoneModeState.decide(now, windows, s, level, chosen, on)
            if (a == Action.None) return s to done
            done += a
            if (a is Action.ApplyMode) level = a.level
            if (a is Action.SetGeneral && ok) level = QuietLevel.NORMAL
            s = PhoneModeState.after(s, a, now, ok, level)
        }
        return s to done
    }

    @Test fun onTimeStartAndEnd() {
        val (s1, a1) = run(start + min, listOf(isha), emptyList(), QuietLevel.NORMAL)
        assertEquals(listOf<Action>(Action.ApplyMode(isha.id, QuietLevel.SILENT, isha.end)), a1)
        assertEquals(ModePhase.ACTIVE, s1.single().phase)
        // Nothing more happens inside the window.
        assertEquals(Action.None, PhoneModeState.decide(start + 10 * min, listOf(isha), s1, QuietLevel.SILENT, QuietLevel.SILENT, true))
        val (s2, a2) = run(isha.end, listOf(isha), s1, QuietLevel.SILENT)
        assertEquals(listOf<Action>(Action.SetGeneral(isha.id)), a2)
        assertEquals(ModePhase.DONE, s2.single().phase)
    }

    @Test fun alreadyQuieterStaysSoAndEndsGeneral() {
        val (s1, a1) = run(start + min, listOf(isha), emptyList(), QuietLevel.DND, chosen = QuietLevel.VIBRATE)
        assertEquals(Action.ApplyMode(isha.id, QuietLevel.DND, isha.end), a1.single())
        assertEquals(QuietLevel.DND, s1.single().applied)
        // At the end the phone goes general, whatever it was before.
        assertEquals(Action.SetGeneral(isha.id), run(isha.end + min, listOf(isha), s1, QuietLevel.DND).second.single())
    }

    @Test fun lateEndPutsBackOnlyWhenUnchanged() {
        val (s1, _) = run(start + min, listOf(isha), emptyList(), QuietLevel.NORMAL)
        val late = isha.end + 3 * 3_600_000L
        // The app was stopped: still silent as Lifora left it → general.
        assertEquals(Action.SetGeneral(isha.id), PhoneModeState.decide(late, listOf(isha), s1, QuietLevel.SILENT, QuietLevel.SILENT, true))
        // The user changed it meanwhile → left alone, only noted.
        assertEquals(Action.MarkDone(isha.id), PhoneModeState.decide(late, listOf(isha), s1, QuietLevel.VIBRATE, QuietLevel.SILENT, true))
    }

    @Test fun userModeAfterPrayerIsLeftAlone() {
        val (s1, _) = run(start + min, listOf(isha), emptyList(), QuietLevel.NORMAL)
        val (s2, _) = run(isha.end, listOf(isha), s1, QuietLevel.SILENT)
        // After the prayer the user silences the phone: nothing touches it until the next window.
        assertEquals(Action.None, PhoneModeState.decide(isha.end + 60 * min, listOf(isha), s2, QuietLevel.SILENT, QuietLevel.SILENT, true))
    }

    @Test fun wholeWindowPassedWhileOffIsOnlyNoted() {
        val (s, a) = run(isha.end + 60 * min, listOf(isha), emptyList(), QuietLevel.NORMAL)
        assertEquals(listOf<Action>(Action.MarkDone(isha.id)), a)
        assertEquals(ModePhase.DONE, s.single().phase)
    }

    @Test fun settingTurnedOffInTheMiddleStillEnds() {
        val (s1, _) = run(start + min, listOf(isha), emptyList(), QuietLevel.NORMAL)
        // Off: no windows any more, the one that is on still ends at its own end.
        assertEquals(Action.None, PhoneModeState.decide(start + 5 * min, emptyList(), s1, QuietLevel.SILENT, null, false))
        assertEquals(Action.SetGeneral(isha.id), PhoneModeState.decide(isha.end, emptyList(), s1, QuietLevel.SILENT, null, false))
        // And nothing new goes on while it is off.
        assertEquals(Action.None, PhoneModeState.decide(start + min, listOf(isha), emptyList(), QuietLevel.NORMAL, QuietLevel.SILENT, false))
    }

    @Test fun failedPutBackIsTriedAgain() {
        val (s1, _) = run(start + min, listOf(isha), emptyList(), QuietLevel.NORMAL)
        val (s2, _) = run(isha.end, listOf(isha), s1, QuietLevel.SILENT, ok = false)
        assertEquals(ModePhase.FAILED, s2.single().phase)
        assertEquals(Action.SetGeneral(isha.id), PhoneModeState.decide(isha.end + 15 * min, listOf(isha), s2, QuietLevel.SILENT, QuietLevel.SILENT, true))
    }

    @Test fun nextWindowStartsAfterTheOneBeforeEnds() {
        val next = ModeSpan("FAJR:2026-12-14", isha.end + 8 * 3_600_000L, isha.end + 9 * 3_600_000L)
        val (s1, _) = run(start + min, listOf(isha, next), emptyList(), QuietLevel.NORMAL)
        // The phone was off from Isha until inside Fajr's window: Isha's end is handled, then Fajr goes on.
        val (s2, a) = run(next.start + min, listOf(isha, next), s1, QuietLevel.SILENT)
        assertEquals(listOf(Action.SetGeneral(isha.id), Action.ApplyMode(next.id, QuietLevel.SILENT, next.end)), a)
        assertTrue(s2.any { it.windowId == next.id && it.phase == ModePhase.ACTIVE })
    }

    @Test fun windowsFollowTheJamaatAndMergeWhenTheyOverlap() {
        val d = LocalDate.of(2026, 12, 13)
        val starts = mapOf(
            Prayer.MAGHRIB to d.atTime(17, 20), Prayer.ISHA to d.atTime(18, 40), Prayer.SUNRISE to d.atTime(6, 30), Prayer.ASR to d.atTime(15, 30),
        )
        val jamaats = mapOf(Prayer.MAGHRIB to d.atTime(17, 25), Prayer.ISHA to d.atTime(18, 55), Prayer.ASR to null)
        val w = PhoneModeWindows.forDay(d, starts, jamaats, before = 10, after = 20, fallbackMinutes = 25)
        assertEquals(3, w.size)
        // No jamaat: from the start for the fallback minutes.
        assertEquals(d.atTime(15, 30)..d.atTime(15, 55), w[0].start..w[0].end)
        // Jamaat-based: 10 before to 20 after.
        assertEquals(d.atTime(17, 15)..d.atTime(17, 45), w[1].start..w[1].end)
        assertEquals("ISHA:2026-12-13", w[2].id)
        assertEquals(d.atTime(18, 45), w[2].start)
        // Overlapping windows become one.
        val merged = PhoneModeWindows.forDay(d, starts, jamaats, before = 45, after = 45, fallbackMinutes = 25)
        assertTrue(merged.any { it.start == d.atTime(16, 40) && it.end == d.atTime(19, 40) })
    }

    @Test fun clockChangesKeepTheRule() {
        // A DST jump moves the wall clock: the window in milliseconds is what counts, and the late rule still holds.
        val zone = ZoneId.of("Europe/London")
        val s = LocalDateTime.of(2026, 3, 29, 0, 50).atZone(zone).toInstant().toEpochMilli()
        val e = LocalDateTime.of(2026, 3, 29, 2, 20).atZone(zone).toInstant().toEpochMilli()
        val w = ModeSpan("ISHA:2026-03-28", s, e)
        // 00:50 to 02:20 on the night the clocks go forward is only half an hour.
        assertEquals(30 * min, e - s)
        val (s1, _) = run(s + min, listOf(w), emptyList(), QuietLevel.NORMAL)
        // The time was set forward by an hour past the end: still silent as left → general.
        assertEquals(Action.SetGeneral(w.id), PhoneModeState.decide(e + 3_600_000L, listOf(w), s1, QuietLevel.SILENT, QuietLevel.SILENT, true))
    }
}
