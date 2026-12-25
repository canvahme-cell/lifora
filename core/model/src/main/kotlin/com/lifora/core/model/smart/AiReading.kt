package com.lifora.core.model.smart

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/** One thing to buy. */
@Serializable
data class BuyItem(val name: String = "", val quantity: String = "", val medicine: Boolean = false)

@Serializable
data class AiLoginField(val type: String = "TEXT", val label: String = "", val value: String = "")

/** A login / key said in the sentence, or facts about one, and what it belongs to. Only ever kept in memory until it is in the Vault. */
@Serializable
data class AiLogin(
    val template: String = "LOGIN",
    val project: String = "",
    val service: String = "",
    val purpose: String = "",
    val section: String? = null,
    val note: String = "",
    val fields: List<AiLoginField> = emptyList(),
)

/**
 * One thing the AI decided to do with what the user said. The AI chooses everything here (kind, title, amount, when,
 * where); the phone only checks it, shows it and saves it. [account], [business] and [category] are ids.
 */
@Serializable
data class AiAction(
    val kind: String = "NOTE",
    val title: String = "",
    val note: String = "",
    val amount: Double? = null,
    val date: String? = null,
    val time: String? = null,
    /** Ring at that time. */
    val remind: Boolean = false,
    /** Ring again and again until it is done. */
    val keepReminding: Boolean = false,
    /** A full alarm (rings until answered) rather than a notification. */
    val alarm: Boolean = false,
    val repeat: String? = null,
    val account: String? = null,
    /** For a transfer: the account the money arrives in. */
    val toAccount: String? = null,
    val business: String? = null,
    val category: String? = null,
    val person: String? = null,
    val items: List<BuyItem> = emptyList(),
    val login: AiLogin? = null,
    /** For PHONE_LOCK: after so many minutes, on which days ("FRIDAY"), or call it off. */
    val minutes: Double? = null,
    val days: List<String> = emptyList(),
    val stop: Boolean = false,
    /** "account" and "business" when the user named them. */
    val said: List<String> = emptyList(),
    /** What the user should look at before saving ("amount", "date"…). */
    val unsure: List<String> = emptyList(),
    /** Names it did not know, as heard: the user is asked whether they are right. */
    val names: List<String> = emptyList(),
) {
    val smartKind: SmartKind? get() = SmartKind.entries.firstOrNull { it.name == kind.trim().uppercase() }
    val day: LocalDate? get() = date?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
    val clock: LocalTime? get() = time?.let { runCatching { LocalTime.parse(it.trim().padStart(5, '0')) }.getOrNull() }
    val amountMinor: Long? get() = amount?.takeIf { it > 0 && it < 1e13 }?.let { BigDecimal.valueOf(it).movePointRight(2).toLong() }

    private fun toLock(): LockAsk {
        val r = repeat?.trim()?.uppercase()
        val on = days.mapNotNull { LockAsk.dayOf(it) }.toSet().ifEmpty { if (r == "WEEKLY") setOfNotNull(day?.dayOfWeek?.value) else emptySet() }
        val regular = r == "DAILY" || r == "WEEKLY"
        return LockAsk(
            minutes = minutes?.takeIf { !regular && !stop && it >= 0 && it <= LockAsk.MOST }?.let { Math.round(it).toInt() },
            day = day.takeIf { !regular }, time = clock, regular = regular, days = if (regular && on.size < 7) on else emptySet(), off = stop,
        )
    }

    fun toProposal() = if (smartKind == SmartKind.PHONE_LOCK) {
        SmartProposal(
            kind = SmartKind.PHONE_LOCK, confidence = if (unsure.isEmpty()) 0.95 else 0.5, title = title.trim(), body = "",
            lock = toLock(), unsure = unsure, names = names, reasons = listOf(Reason(ReasonCode.AI)),
        )
    } else SmartProposal(
        kind = smartKind ?: SmartKind.NOTE,
        confidence = if (unsure.isEmpty()) 0.95 else 0.5,
        title = title.trim(), body = note.trim(), amountMinor = amountMinor, date = day, time = clock,
        categoryId = category, accountId = account, businessUnitId = business, person = person?.trim()?.ifEmpty { null },
        remind = remind || keepReminding || alarm, keepReminding = keepReminding, repeat = repeat?.trim()?.uppercase(),
        items = items.filter { it.name.isNotBlank() }, secret = if (smartKind == SmartKind.SECRET) toSecretDraft() else null,
        alarm = alarm, unsure = unsure, names = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct(), toAccountId = toAccount, said = said.map { it.trim().lowercase() }, reasons = listOf(Reason(ReasonCode.AI)),
    )

    private fun toSecretDraft(): SecretDraft? {
        val fields = login?.fields.orEmpty().mapNotNull { f ->
            val type = FieldType.entries.firstOrNull { it.name == f.type.trim().uppercase() } ?: FieldType.TEXT
            // A password that was not said is a place to fill in; any other empty field says nothing.
            if (f.value.isBlank() && !type.hidden) null else SecretFieldDraft(type, f.label.trim().ifEmpty { type.name.lowercase() }, f.value.trim())
        }
        val template = SecretTemplate.entries.firstOrNull { it.name == login?.template?.trim()?.uppercase() } ?: SecretTemplate.LOGIN
        val l = login ?: return null
        val section = SectionTemplate.entries.firstOrNull { it.name == l.section?.trim()?.uppercase() }
        val name = title.ifBlank { listOf(l.purpose, l.service).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { "Login" } }
        return SecretDraft(
            template, name.trim(), fields, project = l.project.trim(), service = l.service.trim(), purpose = l.purpose.trim(), section = section,
            note = l.note.trim().ifEmpty { note.trim() },
        ).takeIf { it.hasFacts }
    }
}

/** Everything the AI understood from one text. */
@Serializable
data class AiReading(val actions: List<AiAction> = emptyList()) {
    /**
     * What is wrong with this answer, in words the AI can act on; empty when it is fine. Only its form is judged here:
     * what the sentence means stays the AI's decision.
     */
    fun problems(said: String, today: LocalDate? = null): List<String> = buildList {
        if (actions.isEmpty()) add("\"actions\" is empty; give at least one action.")
        actions.forEachIndexed { i, a ->
            val n = i + 1
            if (a.smartKind == null) add("Action $n has the unknown kind \"${a.kind}\".")
            if (a.title.isBlank() && a.smartKind != SmartKind.PHONE_LOCK) add("Action $n has no title.")
            if (copies(a.title, said)) add("The title of action $n repeats the user's sentence. Write only what the thing is, in a few words.")
            if (a.smartKind?.isMoney == true && copies(a.note, said)) add("The note of action $n repeats the user's sentence. Leave it empty.")
            if (today != null && (a.smartKind == SmartKind.TASK || a.smartKind == SmartKind.SHOPPING) && a.day?.isBefore(today) == true) {
                add("Action $n is still to be done, but its date ${a.date} is already past.")
            }
            if (a.smartKind?.isMoney == true && a.amountMinor == null && (a.remind || a.keepReminding || !a.repeat.isNullOrBlank() || numbers(said).isNotEmpty())) {
                add("Action $n is money but has no amount. If it is still to be paid, it is a TASK.")
            }
            if ((a.smartKind == SmartKind.NOTE || a.smartKind == SmartKind.IDEA) && (a.remind || a.keepReminding || !a.repeat.isNullOrBlank())) {
                add("Action $n is only kept, yet it has a reminder. Something to be reminded of is a TASK, or SHOPPING when it is to be bought.")
            }
            if (a.login?.fields.orEmpty().any { f -> f.type.trim().uppercase() in TYPED && f.value.any { it in '\u0980'..'\u09FF' } }) add("The login of action $n has Bangla letters. Write what is typed on an English keyboard.")
            if (actions.take(i).any { it.title.isNotBlank() && it.title.trim() == a.title.trim() && it.smartKind != a.smartKind }) {
                add("Action $n is the same thing as an earlier one under another kind. Keep only the kind that fits best.")
            }
            val m = a.amount
            if (m != null && !comesFrom(m, said)) {
                add("The amount ${BigDecimal.valueOf(m).toPlainString()} of action $n is not in the message, which has these numbers: ${numbers(said).joinToString { it.toPlainString() }}. Read it again.")
            }
            if (a.smartKind == SmartKind.TRANSFER && a.account != null && a.account == a.toAccount) add("Action $n moves money from an account to the same account. Leave out the one that was not said.")
            if (a.smartKind == SmartKind.PHONE_LOCK) {
                if (!a.stop && a.minutes == null && a.clock == null && "time" !in a.unsure) add("Action $n locks the phone but has neither minutes nor time. If they did not say when, put \"time\" in unsure.")
                if (a.minutes != null && (a.minutes < 0 || a.minutes > LockAsk.MOST)) add("The minutes of action $n must be from 0 to ${LockAsk.MOST}.")
                if (!a.repeat.isNullOrBlank() && a.repeat.trim().uppercase() !in setOf("DAILY", "WEEKLY")) add("The phone's lock in action $n can only repeat DAILY or WEEKLY.")
                a.days.filter { LockAsk.dayOf(it) == null }.forEach { add("\"$it\" in the days of action $n is not a day like FRIDAY.") }
                if (a.repeat?.trim()?.uppercase() == "WEEKLY" && a.days.isEmpty() && a.day == null) add("Action $n repeats weekly, so it needs days.")
            } else if (a.repeat?.trim()?.uppercase() in setOf("WEEKLY", "MONTHLY", "YEARLY") && a.day == null) add("Action $n repeats, so its date must be the first day it falls on.")
            if (!a.date.isNullOrBlank() && a.day == null) add("The date \"${a.date}\" of action $n is not yyyy-mm-dd.")
            if (!a.time.isNullOrBlank() && a.clock == null) add("The time \"${a.time}\" of action $n is not HH:mm (24 hours).")
        }
    }

    /**
     * Marks what the user must look at because the phone could not confirm it. An amount that was really said (as digits,
     * in words, or the sum of what was said) needs no second look, whatever the AI felt about it.
     */
    fun checked(said: String): AiReading = copy(actions = actions.map { a ->
        val m = a.amount
        val sure = m == null || comesFrom(m, said)
        val marks = (if (sure) a.unsure - "amount" else a.unsure + "amount") +
            listOfNotNull("title".takeIf { copies(a.title, said) }, "date".takeIf { !a.date.isNullOrBlank() && a.day == null }, "time".takeIf { !a.time.isNullOrBlank() && a.clock == null })
        a.copy(unsure = marks.distinct())
    })

    companion object {
        private val TYPED = setOf("USERNAME", "PASSWORD", "EMAIL", "URL", "PHONE", "PIN", "OTP", "SECRET", "NUMBER")

        private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

        /** The reading in an AI's reply (JSON, perhaps with words around it); null when any part of it is unreadable. */
        fun parse(reply: String): AiReading? {
            val start = reply.indexOf('{')
            val end = reply.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return runCatching {
                val o = json.parseToJsonElement(reply.substring(start, end + 1)).jsonObject
                val list = o["actions"]?.jsonArray?.toList() ?: listOf(o)
                AiReading(list.map { json.decodeFromJsonElement(AiAction.serializer(), it) })
            }.getOrNull()
        }

        /** A long sentence taken over nearly whole. */
        internal fun copies(part: String, said: String): Boolean {
            fun norm(s: String) = s.lowercase().split(Regex("[\\s,;.।!?]+")).filter { it.isNotBlank() }
            val a = norm(part)
            val b = norm(said)
            return b.size >= 7 && a.size >= b.size * 0.8 && a.count { it in b } >= a.size * 0.9
        }

        /** [amount] was said, or is a sum of numbers that were, or a price times how many. */
        internal fun comesFrom(amount: Double, said: String): Boolean {
            val target = BigDecimal.valueOf(amount)
            val n = numbers(said).take(10)
            if (n.any { a -> a.compareTo(target) == 0 || n.any { b -> (a * b).compareTo(target) == 0 } }) return true
            return (1 until (1 shl n.size)).any { set -> n.filterIndexed { i, _ -> set and (1 shl i) != 0 }.fold(BigDecimal.ZERO, BigDecimal::add).compareTo(target) == 0 }
        }

        /** The numbers in the text, spoken ones too ("বাইশশো" is 2200). */
        internal fun numbers(said: String): List<BigDecimal> =
            Regex("\\d[\\d,]*(\\.\\d+)?").findAll(SpokenNumbers.normalize(BanglaLatin.digitsToAscii(said), banglaDigits = false)).mapNotNull { it.value.replace(",", "").toBigDecimalOrNull() }.toList()
    }
}
