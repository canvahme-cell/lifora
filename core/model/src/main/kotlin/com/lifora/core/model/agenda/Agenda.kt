package com.lifora.core.model.agenda

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What an entry of the all-in-one timeline is. Each kind is drawn with its own icon and words. */
enum class AgendaKind {
    TASK, CALL, MEDICINE, PRAYER, JAMAAT, DUE_IN, DUE_OUT, PAYMENT_IN, PAYMENT_OUT, BILL, BILL_INCOME,
    GOAL, PROJECT, VACCINE, VISIT, APPOINTMENT, DOCUMENT, WARRANTY, HABIT, RENT, EXAM, FESTIVAL, BAZAR, VEHICLE,
}

/** The filter chips: each kind belongs to one. */
enum class AgendaGroup { TASKS, HEALTH, PRAYER, MONEY, GOALS, OTHER }

enum class AgendaStatus { UPCOMING, DONE, MISSED }

/**
 * One thing on the timeline. [title] is the user's own text (task title, person, medicine…); [detail] is extra raw
 * text (dose, time, place). [refId] opens it; [ref2] is a second key when needed (medicine name, prayer name, slot).
 */
data class AgendaItem(
    val key: String,
    val kind: AgendaKind,
    val at: Long,
    val title: String,
    val status: AgendaStatus,
    val detail: String = "",
    val allDay: Boolean = false,
    val amountMinor: Long? = null,
    val currency: String? = null,
    val refId: String = "",
    val ref2: String = "",
    val ref3: String = "",
    /** Still waiting for an answer (an overdue task, due or bill): shown under Missed whatever the time window. */
    val open: Boolean = false,
) {
    val group: AgendaGroup get() = Agenda.groupOf(kind)
}

/** Quick time windows; CUSTOM uses the dates the user picked. */
enum class AgendaRange(val hours: Long) { H6(6), H12(12), TODAY(0), D3(72), D7(168), D30(720), CUSTOM(0) }

object Agenda {
    fun groupOf(k: AgendaKind): AgendaGroup = when (k) {
        AgendaKind.TASK, AgendaKind.CALL, AgendaKind.HABIT -> AgendaGroup.TASKS
        AgendaKind.MEDICINE, AgendaKind.VACCINE, AgendaKind.VISIT, AgendaKind.APPOINTMENT -> AgendaGroup.HEALTH
        AgendaKind.PRAYER, AgendaKind.JAMAAT -> AgendaGroup.PRAYER
        AgendaKind.DUE_IN, AgendaKind.DUE_OUT, AgendaKind.PAYMENT_IN, AgendaKind.PAYMENT_OUT, AgendaKind.BILL, AgendaKind.BILL_INCOME,
        AgendaKind.RENT, AgendaKind.BAZAR -> AgendaGroup.MONEY
        AgendaKind.GOAL, AgendaKind.PROJECT, AgendaKind.EXAM, AgendaKind.FESTIVAL -> AgendaGroup.GOALS
        AgendaKind.DOCUMENT, AgendaKind.WARRANTY, AgendaKind.VEHICLE -> AgendaGroup.OTHER
    }

    /**
     * The time window for a status: what is coming looks forward from now; what is done or missed looks back.
     * TODAY is the whole day either way; CUSTOM is [customFrom]..[customTo] (whole days).
     */
    fun window(range: AgendaRange, status: AgendaStatus, now: Long, zone: ZoneId = ZoneId.systemDefault(), customFrom: LocalDate? = null, customTo: LocalDate? = null): Pair<Long, Long> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun start(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        return when (range) {
            AgendaRange.TODAY -> start(today) to start(today.plusDays(1)) - 1
            AgendaRange.CUSTOM -> {
                val a = customFrom ?: today
                val b = customTo ?: a
                start(minOf(a, b)) to start(maxOf(a, b).plusDays(1)) - 1
            }
            else -> if (status == AgendaStatus.UPCOMING) now to now + range.hours * 3_600_000L else now - range.hours * 3_600_000L to now
        }
    }

    /**
     * Items of [status] inside [from]..[to] and in [groups] (empty = all), in time order (done and missed: newest
     * first). With [hidePrayers], "all" leaves the prayers out (choosing the Prayer filter still shows them).
     */
    fun select(items: List<AgendaItem>, status: AgendaStatus, from: Long, to: Long, groups: Set<AgendaGroup>, hidePrayers: Boolean = false): List<AgendaItem> =
        items.filter {
            it.status == status && (it.at in from..to || (it.open && status == AgendaStatus.MISSED && it.at < from)) &&
                (if (groups.isEmpty()) !(hidePrayers && it.group == AgendaGroup.PRAYER) else it.group in groups)
        }
            .let { l -> if (status == AgendaStatus.UPCOMING) l.sortedBy { it.at } else l.sortedByDescending { it.at } }

    /** Money coming in and going out among [items] (base currency only; others are skipped). */
    fun moneyTotals(items: List<AgendaItem>, base: String): Pair<Long, Long> {
        var inn = 0L
        var out = 0L
        items.filter { it.amountMinor != null && (it.currency == null || it.currency == base) }.forEach { i ->
            when (i.kind) {
                AgendaKind.DUE_IN, AgendaKind.PAYMENT_IN, AgendaKind.BILL_INCOME, AgendaKind.RENT -> inn += i.amountMinor!!
                AgendaKind.DUE_OUT, AgendaKind.PAYMENT_OUT, AgendaKind.BILL, AgendaKind.BAZAR -> out += i.amountMinor!!
                else -> Unit
            }
        }
        return inn to out
    }

    /** Occurrences of a schedule from [first], stepping with [next], that fall in [from]..[to] (at most [max]). */
    fun occurrences(first: Long, from: Long, to: Long, max: Int = 60, next: (Long) -> Long): List<Long> {
        val out = ArrayList<Long>()
        var t = first
        var guard = 0
        while (t <= to && guard++ < 1000 && out.size < max) {
            if (t >= from) out += t
            val n = next(t)
            if (n <= t) break
            t = n
        }
        return out
    }
}
