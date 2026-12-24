package com.lifora.core.model.smart

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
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
data class AiLoginField(val type: String = "TEXT", val value: String = "")

/** A login / key said in the sentence. Only ever kept in memory until it is in the Vault. */
@Serializable
data class AiLogin(val template: String = "LOGIN", val fields: List<AiLoginField> = emptyList())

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
    val business: String? = null,
    val category: String? = null,
    val person: String? = null,
    val items: List<BuyItem> = emptyList(),
    val login: AiLogin? = null,
    /** What the user should look at before saving ("amount", "date"…). */
    val unsure: List<String> = emptyList(),
) {
    val smartKind: SmartKind? get() = SmartKind.entries.firstOrNull { it.name == kind.trim().uppercase() }
    val day: LocalDate? get() = date?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
    val clock: LocalTime? get() = time?.let { runCatching { LocalTime.parse(it.trim().padStart(5, '0')) }.getOrNull() }
    val amountMinor: Long? get() = amount?.takeIf { it > 0 && it < 1e13 }?.let { BigDecimal.valueOf(it).movePointRight(2).toLong() }

    fun toProposal() = SmartProposal(
        kind = smartKind ?: SmartKind.NOTE,
        confidence = if (unsure.isEmpty()) 0.95 else 0.5,
        title = title.trim(), body = note.trim(), amountMinor = amountMinor, date = day, time = clock,
        categoryId = category, accountId = account, businessUnitId = business, person = person?.trim()?.ifEmpty { null },
        remind = remind || keepReminding || alarm, keepReminding = keepReminding, repeat = repeat?.trim()?.uppercase(),
        items = items.filter { it.name.isNotBlank() }, secret = if (smartKind == SmartKind.SECRET) toSecretDraft() else null,
        alarm = alarm, unsure = unsure, reasons = listOf(Reason(ReasonCode.AI)),
    )

    private fun toSecretDraft(): SecretDraft? {
        val fields = login?.fields.orEmpty().mapNotNull { f ->
            val type = FieldType.entries.firstOrNull { it.name == f.type.trim().uppercase() } ?: FieldType.TEXT
            f.value.trim().ifEmpty { null }?.let { SecretFieldDraft(type, type.name.lowercase(), it) }
        }
        if (fields.isEmpty()) return null
        val template = SecretTemplate.entries.firstOrNull { it.name == login?.template?.trim()?.uppercase() } ?: SecretTemplate.LOGIN
        return SecretDraft(template, title.ifBlank { "Login" }, fields)
    }
}

/** Everything the AI understood from one text. */
@Serializable
data class AiReading(val actions: List<AiAction> = emptyList()) {
    /**
     * What is wrong with this answer, in words the AI can act on; empty when it is fine. Only its form is judged here:
     * what the sentence means stays the AI's decision.
     */
    fun problems(said: String): List<String> = buildList {
        if (actions.isEmpty()) add("\"actions\" is empty; give at least one action.")
        actions.forEachIndexed { i, a ->
            val n = i + 1
            if (a.smartKind == null) add("Action $n has the unknown kind \"${a.kind}\".")
            if (a.title.isBlank()) add("Action $n has no title.")
            if (copies(a.title, said)) add("The title of action $n repeats the user's sentence. Write only what the thing is, in a few words.")
            if (a.smartKind?.isMoney == true && copies(a.note, said)) add("The note of action $n repeats the user's sentence. Leave it empty.")
            if (!a.date.isNullOrBlank() && a.day == null) add("The date \"${a.date}\" of action $n is not yyyy-mm-dd.")
            if (!a.time.isNullOrBlank() && a.clock == null) add("The time \"${a.time}\" of action $n is not HH:mm (24 hours).")
        }
    }

    /** Marks an amount the user did not say in digits, so the screen asks them to look at it. */
    fun checked(said: String): AiReading {
        val spoken = numbers(said)
        return copy(actions = actions.map { a ->
            val m = a.amount
            if (m == null || spoken.any { it.compareTo(BigDecimal.valueOf(m)) == 0 }) a else a.copy(unsure = (a.unsure + "amount").distinct())
        })
    }

    companion object {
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

        internal fun numbers(said: String): List<BigDecimal> =
            Regex("\\d[\\d,]*(\\.\\d+)?").findAll(BanglaLatin.digitsToAscii(said)).mapNotNull { it.value.replace(",", "").toBigDecimalOrNull() }.toList()
    }
}
