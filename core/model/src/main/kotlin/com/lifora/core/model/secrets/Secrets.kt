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
)

@Serializable
enum class ItemKind { ITEM, TEMPLATE }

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
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    val templateEnum: SecretTemplate get() = SecretTemplate.entries.firstOrNull { it.name == template } ?: SecretTemplate.CUSTOM

    /** Text used for searching: titles, labels, tags, notes and non-secret values. Never secret values. */
    fun searchText(): String = buildString {
        append(title).append(' ').append(notes).append(' ')
        tags.forEach { append(it).append(' ') }
        fields.forEach { f ->
            append(f.label).append(' ')
            if (!f.type.hidden) append(f.value).append(' ')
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
    SIGNING_KEY(listOf("key_alias" to FieldType.TEXT, "keystore_password" to FieldType.PASSWORD, "key_password" to FieldType.PASSWORD, "keystore_base64" to FieldType.SECRET, "sha1" to FieldType.TEXT, "sha256" to FieldType.TEXT)),
    APP_PROJECT(listOf("platform" to FieldType.TEXT, "package_or_url" to FieldType.URL, "repository" to FieldType.URL, "github_account" to FieldType.TEXT, "database" to FieldType.TEXT, "hosting" to FieldType.TEXT, "store_listing" to FieldType.URL)),
    BANK_CARD(listOf("card_holder" to FieldType.TEXT, "card_number" to FieldType.SECRET, "expiry" to FieldType.TEXT, "cvv" to FieldType.PIN, "pin" to FieldType.PIN, "bank" to FieldType.TEXT)),
    MOBILE_BANKING(listOf("provider" to FieldType.TEXT, "phone" to FieldType.PHONE, "pin" to FieldType.PIN)),
    WIFI(listOf("network_name" to FieldType.TEXT, "password" to FieldType.PASSWORD, "security" to FieldType.TEXT)),
    SECURE_NOTE(listOf("note" to FieldType.SECRET)),
    RECOVERY_CODES(listOf("service" to FieldType.TEXT, "backup_codes" to FieldType.SECRET)),
    CUSTOM(emptyList()),
}
