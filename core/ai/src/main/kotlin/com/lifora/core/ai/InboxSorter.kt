package com.lifora.core.ai

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.smart.SecretDraft
import com.lifora.core.model.smart.SecretFieldDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** One parsed field of a login the AI pulled out of a capture. */
@Serializable
data class SecretLine(val type: String = "TEXT", val value: String = "")

/** A login / key the AI recognised, to stage into the Vault (never a plain note). */
@Serializable
data class SecretBlock(val template: String = "LOGIN", val title: String = "", val fields: List<SecretLine> = emptyList())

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
    val secret: SecretBlock? = null,
) {
    val dueDate: LocalDate? get() = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** The login as a [SecretDraft] to stage into the Vault, or null when there is no usable login. */
    fun toSecretDraft(): SecretDraft? {
        val s = secret ?: return null
        val template = SecretTemplate.entries.firstOrNull { it.name == s.template.uppercase() } ?: SecretTemplate.LOGIN
        val fields = s.fields.mapNotNull { line ->
            val type = FieldType.entries.firstOrNull { it.name == line.type.uppercase() } ?: FieldType.TEXT
            line.value.trim().takeIf { it.isNotEmpty() }?.let { SecretFieldDraft(type, line.type.lowercase(), it) }
        }
        if (fields.isEmpty()) return null
        return SecretDraft(template, s.title.ifBlank { title.ifBlank { "Login" } }, fields)
    }
}

@Singleton
class InboxSorter @Inject constructor(private val assistant: AssistantRepository) {

    suspend fun propose(text: String, today: LocalDate = LocalDate.now(), categories: List<String> = emptyList()): InboxProposal {
        val system = """
            You sort quick notes captured in Lifora, a personal life and money app in Bangladesh. Today is $today.
            The text often comes from Bangla speech-to-text, so it may be mis-heard, mixed Bangla+English, or run together.
            Read the real intent and clean it up. Reply with ONE JSON object only, no other text:
            {"kind": "TASK|NOTE|IDEA|EXPENSE|INCOME|SECRET", "title": "...", "body": "...", "amount": number or null,
             "date": "yyyy-mm-dd" or null, "person": "..." or null, "category": "..." or null,
             "secret": {"template": "LOGIN|EMAIL_ACCOUNT|GITHUB|SERVER|WIFI|DATABASE|API_KEY|BANK_CARD|MOBILE_BANKING|CUSTOM",
                        "title": "...", "fields": [{"type": "USERNAME|PASSWORD|EMAIL|URL|PIN|OTP|SECRET|TEXT", "value": "..."}]} or null}
            kind: TASK for something to do (date = when it is due, if said). EXPENSE / INCOME for money spent or received (amount in BDT).
            SECRET when it is a login, password, PIN, API key, Wi-Fi password or any account credential. IDEA for an idea. NOTE otherwise.
            SECRET rules: put the credential ONLY in "secret" (never in title/body). Pick the closest template from the service
            (ubuntu/ssh/vps -> SERVER, github -> GITHUB, gmail/google -> EMAIL_ACCOUNT, wifi/router -> WIFI). "title" of secret is the
            account/service name.
            English rule: a username, password, email, URL, API key, app or service name and other words normally written in English
            must be output in correct English/Latin even when spoken in Bangla or mis-heard — use your knowledge to fix them
            (for example a mis-heard service name like "uban" becomes "ubuntu", and a Bangla-spelled name or word is written
            in its normal English/Latin spelling).
            Money rule: for EXPENSE / INCOME put the number in "amount" only; NEVER repeat the amount in "title" or "body". Keep body a
            short clean description (e.g. "সকালের নাস্তা") or empty.
            For everything else keep the user's language in title and body. Convert Bangla digits to Western.
            title: short (under 60 characters). body: the rest, or empty.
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
            val kind = p.kind.uppercase().takeIf { it in setOf("TASK", "NOTE", "IDEA", "EXPENSE", "INCOME", "SECRET") } ?: "NOTE"
            // A SECRET with no usable fields falls back to a note, so nothing silently vanishes.
            if (kind == "SECRET" && p.toSecretDraft() == null) return p.copy(kind = "NOTE", secret = null)
            return p.copy(kind = kind)
        }
    }
}
