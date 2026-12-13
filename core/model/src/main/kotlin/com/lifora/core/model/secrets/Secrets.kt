package com.lifora.core.model.secrets

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class FieldType {
    TEXT, USERNAME, EMAIL, URL, PHONE, NUMBER, DATE,
    PASSWORD, PIN,

    /** Long secrets: API keys, tokens, connection strings, SSH keys. Hidden until revealed. */
    SECRET,
    MULTILINE,

    /** Two-factor setup key (Base32 or otpauth:// link); the app shows the current 6-digit code. */
    OTP,

    /** A file kept encrypted in the vault (a keystore…). The value is a [FileRef] as JSON. */
    FILE,
    ;

    val hidden: Boolean get() = this == PASSWORD || this == PIN || this == SECRET || this == OTP
}

@Serializable
data class SecretField(
    val id: String,
    /** Built-in label key (translated in the app); [label] wins when not empty. */
    val labelKey: String? = null,
    val label: String = "",
    val type: FieldType = FieldType.TEXT,
    val value: String = "",
    /** Earlier values of a hidden field (newest first, at most [MAX_HISTORY]), kept encrypted with the item. */
    val history: List<OldValue> = emptyList(),
) {
    companion object { const val MAX_HISTORY = 5 }
}

@Serializable
data class OldValue(val value: String, val changedAt: Long)

/** Keeps the old values of hidden fields that changed between [before] and [after]. Pure. */
object FieldHistory {
    fun carry(before: SecretItem?, after: SecretItem, now: Long): SecretItem {
        if (before == null) return after
        val old = before.allFields().associate { it.second.id to it.second }
        fun f(x: SecretField): SecretField {
            val prev = old[x.id] ?: return x
            val kept = if (prev.type.hidden && prev.value.isNotEmpty() && prev.value != x.value) listOf(OldValue(prev.value, now)) + prev.history else prev.history
            return x.copy(history = kept.take(SecretField.MAX_HISTORY))
        }
        return after.copy(fields = after.fields.map(::f), sections = after.sections.map { s -> s.copy(fields = s.fields.map(::f)) })
    }
}

@Serializable
enum class ItemKind { ITEM, TEMPLATE }

/** A file kept in the vault: its encrypted copy's id, name, size and SHA-256 (of the plain file). */
@Serializable
data class FileRef(val fileId: String, val name: String, val size: Long, val sha256: String) {
    fun encode(): String = SecretItem.json.encodeToString(serializer(), this)

    companion object {
        fun decode(value: String): FileRef? = runCatching { SecretItem.json.decodeFromString(serializer(), value) }.getOrNull()
    }
}

/**
 * A part of an item with its own fields, e.g. an app's upload key, Firebase or Play Console. What belongs to one
 * project lives in its sections; what several projects share (one GitHub account) is a linked item instead.
 */
@Serializable
data class SecretSection(
    val id: String,
    val title: String = "",
    /** A [SectionTemplate] name. */
    val template: String = SectionTemplate.CUSTOM.name,
    val fields: List<SecretField> = emptyList(),
    val collapsed: Boolean = false,
    /** dev, staging, prod or "" — which setup of the project this part belongs to. */
    val env: String = "",
) {
    val templateEnum: SectionTemplate get() = SectionTemplate.entries.firstOrNull { it.name == template } ?: SectionTemplate.CUSTOM
}

/** Ready-made sections for an app or project. */
enum class SectionTemplate(val fields: List<Pair<String, FieldType>>) {
    UPLOAD_KEY(SIGNING), APP_SIGNING_KEY(SIGNING),
    FIREBASE(listOf("project_id" to FieldType.TEXT, "console_url" to FieldType.URL, "web_api_key" to FieldType.SECRET, "service_account" to FieldType.FILE)),
    PLAY_CONSOLE(listOf("account" to FieldType.EMAIL, "package_or_url" to FieldType.URL, "service_account" to FieldType.FILE)),
    APP_STORE(listOf("apple_id" to FieldType.EMAIL, "team_id" to FieldType.TEXT, "bundle_id" to FieldType.TEXT, "api_key" to FieldType.SECRET)),
    DATABASE(listOf("host" to FieldType.URL, "db_name" to FieldType.TEXT, "username" to FieldType.USERNAME, "password" to FieldType.PASSWORD, "connection_string" to FieldType.SECRET)),
    API_KEYS(listOf("provider" to FieldType.TEXT, "api_key" to FieldType.SECRET, "api_secret" to FieldType.SECRET, "expires" to FieldType.DATE)),
    HOSTING(listOf("host" to FieldType.URL, "username" to FieldType.USERNAME, "password" to FieldType.PASSWORD, "control_panel" to FieldType.URL)),
    DOMAIN(listOf("domain" to FieldType.URL, "registrar" to FieldType.TEXT, "renewal_date" to FieldType.DATE)),
    CUSTOM(emptyList()),
    ;

    val isSigning: Boolean get() = this == UPLOAD_KEY || this == APP_SIGNING_KEY
}

/** The fields of a signing key (as an item or as a section). */
val SIGNING: List<Pair<String, FieldType>> = listOf(
    "keystore_file" to FieldType.FILE, "key_alias" to FieldType.TEXT, "keystore_password" to FieldType.PASSWORD, "key_password" to FieldType.PASSWORD,
    "sha1" to FieldType.TEXT, "sha256" to FieldType.TEXT, "not_after" to FieldType.DATE,
)

/** Everything about one vault item. Stored only as encrypted JSON. */
@Serializable
data class SecretItem(
    val id: String,
    val kind: ItemKind = ItemKind.ITEM,
    val template: String = SecretTemplate.CUSTOM.name,
    /** For items made from a user template. */
    val customTemplateId: String? = null,
    val title: String = "",
    val fields: List<SecretField> = emptyList(),
    val notes: String = "",
    val tags: List<String> = emptyList(),
    /** Other vault items this one uses, e.g. an app → its GitHub account, database and API keys. */
    val links: List<String> = emptyList(),
    val favorite: Boolean = false,
    /** Parts of this item with their own fields (an app's signing keys, Firebase…). */
    val sections: List<SecretSection> = emptyList(),
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val templateEnum: SecretTemplate get() = SecretTemplate.entries.firstOrNull { it.name == template } ?: SecretTemplate.CUSTOM

    /** Every field with the section it is in (null = the item's own fields). */
    fun allFields(): List<Pair<SecretSection?, SecretField>> = fields.map { null to it } + sections.flatMap { s -> s.fields.map { s to it } }

    /** Text used for searching: titles, labels, tags, notes, section titles and non-secret values. Never secret values. */
    fun searchText(): String = buildString {
        append(title).append(' ').append(notes).append(' ')
        tags.forEach { append(it).append(' ') }
        sections.forEach { append(it.title).append(' ') }
        allFields().forEach { (_, f) ->
            append(f.label).append(' ').append(f.labelKey.orEmpty()).append(' ')
            if (!f.type.hidden && f.type != FieldType.FILE) append(f.value).append(' ')
            if (f.type == FieldType.FILE) FileRef.decode(f.value)?.let { append(it.name).append(' ') }
        }
    }.lowercase()

    /** A short, non-secret line for lists: the first username/email/URL value. */
    fun subtitle(): String = fields.firstOrNull {
        (it.type == FieldType.USERNAME || it.type == FieldType.EMAIL || it.type == FieldType.URL || it.type == FieldType.TEXT) && it.value.isNotBlank()
    }?.value.orEmpty()

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
        fun decode(text: String): SecretItem = json.decodeFromString(serializer(), text)
    }

    fun encode(): String = json.encodeToString(serializer(), this)
}

/** Ready-made layouts. Every item can still get extra fields of any type. */
enum class SecretTemplate(val fields: List<Pair<String, FieldType>>) {
    LOGIN(listOf("username" to FieldType.USERNAME, "email" to FieldType.EMAIL, "password" to FieldType.PASSWORD, "website" to FieldType.URL, "otp" to FieldType.OTP)),
    EMAIL_ACCOUNT(listOf("email" to FieldType.EMAIL, "password" to FieldType.PASSWORD, "recovery_email" to FieldType.EMAIL, "recovery_phone" to FieldType.PHONE, "backup_codes" to FieldType.SECRET, "otp" to FieldType.OTP)),
    GITHUB(listOf("username" to FieldType.USERNAME, "email" to FieldType.EMAIL, "password" to FieldType.PASSWORD, "access_token" to FieldType.SECRET, "ssh_key" to FieldType.SECRET, "otp" to FieldType.OTP, "backup_codes" to FieldType.SECRET)),
    DATABASE(listOf("db_type" to FieldType.TEXT, "host" to FieldType.URL, "port" to FieldType.NUMBER, "db_name" to FieldType.TEXT, "username" to FieldType.USERNAME, "password" to FieldType.PASSWORD, "connection_string" to FieldType.SECRET, "anon_key" to FieldType.SECRET, "service_key" to FieldType.SECRET, "dashboard_url" to FieldType.URL)),
    API_KEY(listOf("provider" to FieldType.TEXT, "api_key" to FieldType.SECRET, "api_secret" to FieldType.SECRET, "expires" to FieldType.DATE, "dashboard_url" to FieldType.URL)),
    SERVER(listOf("host" to FieldType.URL, "ip" to FieldType.TEXT, "port" to FieldType.NUMBER, "username" to FieldType.USERNAME, "password" to FieldType.PASSWORD, "ssh_key" to FieldType.SECRET, "control_panel" to FieldType.URL)),
    DOMAIN_HOSTING(listOf("domain" to FieldType.URL, "registrar" to FieldType.TEXT, "username" to FieldType.USERNAME, "password" to FieldType.PASSWORD, "renewal_date" to FieldType.DATE, "dns_notes" to FieldType.MULTILINE)),
    SIGNING_KEY(SIGNING),
    APP_PROJECT(listOf("platform" to FieldType.TEXT, "package_or_url" to FieldType.URL, "repository" to FieldType.URL, "github_account" to FieldType.TEXT, "database" to FieldType.TEXT, "hosting" to FieldType.TEXT, "store_listing" to FieldType.URL)),
    BANK_CARD(listOf("card_holder" to FieldType.TEXT, "card_number" to FieldType.SECRET, "expiry" to FieldType.TEXT, "cvv" to FieldType.PIN, "pin" to FieldType.PIN, "bank" to FieldType.TEXT)),
    MOBILE_BANKING(listOf("provider" to FieldType.TEXT, "phone" to FieldType.PHONE, "pin" to FieldType.PIN)),
    WIFI(listOf("network_name" to FieldType.TEXT, "password" to FieldType.PASSWORD, "security" to FieldType.TEXT)),
    SECURE_NOTE(listOf("note" to FieldType.SECRET)),
    RECOVERY_CODES(listOf("service" to FieldType.TEXT, "backup_codes" to FieldType.SECRET)),
    CUSTOM(emptyList()),
}
