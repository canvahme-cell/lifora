package com.lifora.core.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** What the AI suggests a captured note should become. Nothing happens until the user accepts it. */
@Serializable
data class InboxProposal(
    val kind: String = "NOTE",
    val title: String = "",
    val body: String = "",
    val amount: Double? = null,
    val date: String? = null,
    val person: String? = null,
    val category: String? = null,
) {
    val dueDate: LocalDate? get() = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}

@Singleton
class InboxSorter @Inject constructor(private val assistant: AssistantRepository) {

    suspend fun propose(text: String, today: LocalDate = LocalDate.now(), categories: List<String> = emptyList()): InboxProposal {
        val system = """
            You sort quick notes captured in Lifora, a personal life and money app in Bangladesh. Today is $today.
            Reply with one JSON object only, no other text:
            {"kind": "TASK|NOTE|IDEA|EXPENSE|INCOME", "title": "...", "body": "...", "amount": number or null, "date": "yyyy-mm-dd" or null, "person": "..." or null, "category": "..." or null}
            kind: TASK for something to do (date = when it is due, if said), EXPENSE / INCOME for money spent or received (amount in BDT),
            IDEA for an idea, NOTE otherwise. Keep the user's language (Bangla or English) in title and body. Convert Bangla digits.
            title: short (under 60 characters). body: the rest of the note, or empty.
        """.trimIndent() + if (categories.isEmpty()) "" else "\ncategory: for EXPENSE / INCOME pick exactly one of: " + categories.joinToString(", ") + " (or null)."
        return parse(assistant.complete(system, text)) ?: InboxProposal("NOTE", text.lines().first().take(60), text)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(reply: String): InboxProposal? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val p = runCatching { json.decodeFromString(InboxProposal.serializer(), reply.substring(start, end + 1)) }.getOrNull() ?: return null
        val kind = p.kind.uppercase().takeIf { it in setOf("TASK", "NOTE", "IDEA", "EXPENSE", "INCOME") } ?: "NOTE"
        return p.copy(kind = kind)
    }
    }
}
