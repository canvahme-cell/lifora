package com.lifora.core.data.secrets

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretSection
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.security.vault.PasswordGenerator
import com.lifora.core.security.vault.Strength
import java.security.MessageDigest

/** The vault list's filter chips. Several chosen together must all hold. */
enum class VaultChip { PASSWORD, PIN, SECRET, OTP, SIGNING, CARD, WIFI, URL, NOTE, FAVORITE, WEAK, REUSED, OLD, EXPIRING, RECENT }

enum class VaultSort { NAME, CHANGED, USED }

/** One field in the "Fields" view: which item and section it is in. */
data class FieldRow(val item: SecretItem, val section: SecretSection?, val field: SecretField)

/** How healthy the passwords are: weak ones, ones used in several items, items not changed for a year. Pure. */
object PasswordHealth {
    const val YEAR_MS = 365L * 86_400_000L

    fun weak(password: String): Boolean = password.isNotEmpty() && PasswordGenerator.strength(password) <= Strength.WEAK

    /** Fingerprints of passwords that appear in more than one item (values are never kept as they are). */
    fun reusedPrints(items: List<SecretItem>): Set<String> = items.flatMap { i ->
        i.allFields().filter { (_, f) -> f.type == FieldType.PASSWORD && f.value.isNotEmpty() }.map { (_, f) -> print(f.value) to i.id }.distinct()
    }.groupBy({ it.first }, { it.second }).filterValues { it.toSet().size > 1 }.keys

    fun print(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    fun old(item: SecretItem, now: Long): Boolean = item.updatedAt > 0 && now - item.updatedAt > YEAR_MS

    data class Report(val weak: Int, val reused: Int, val expiring: Int)

    fun report(items: List<SecretItem>, now: Long): Report {
        val reused = reusedPrints(items)
        return Report(
            weak = items.count { i -> i.allFields().any { (_, f) -> f.type == FieldType.PASSWORD && weak(f.value) } },
            reused = items.count { i -> i.allFields().any { (_, f) -> f.type == FieldType.PASSWORD && f.value.isNotEmpty() && print(f.value) in reused } },
            expiring = items.count { VaultExpiry.soon(it, now) },
        )
    }
}

/** Dates that run out: expiry, renewal and a certificate's end, within 60 days. */
object VaultExpiry {
    private val KEYS = setOf("expires", "renewal_date", "not_after", "expiry")

    fun isExpiryField(f: SecretField): Boolean = f.type == FieldType.DATE &&
        (f.labelKey in KEYS || Regex("expir|renew|valid|মেয়াদ|নবায়ন", RegexOption.IGNORE_CASE).containsMatchIn(f.label))

    fun dates(item: SecretItem): List<Long> = item.allFields().mapNotNull { (_, f) -> if (isExpiryField(f)) f.value.toLongOrNull() else null }

    fun soon(item: SecretItem, now: Long, days: Int = 60): Boolean = dates(item).any { it - now <= days * 86_400_000L }
}

/** The vault list's filtering and sorting, pure and unit tested. Secret values are only compared, never searched. */
object VaultFilter {
    fun items(
        items: List<SecretItem>, query: String, chips: Set<VaultChip>, now: Long,
        recent: Map<String, Long> = emptyMap(), tag: String? = null, sort: VaultSort = VaultSort.NAME,
    ): List<SecretItem> {
        val reused = if (VaultChip.REUSED in chips) PasswordHealth.reusedPrints(items) else emptySet()
        val q = query.trim().lowercase()
        return items.filter { i ->
            (q.isEmpty() || i.searchText().contains(q)) && (tag == null || tag in i.tags) && chips.all { c -> itemHas(i, c, now, recent, reused) }
        }.let { l -> sorted(l, sort, recent) }
    }

    /** Every hidden field (passwords, PINs, keys, OTPs, files) as its own row, filtered the same way. */
    fun fields(items: List<SecretItem>, query: String, chips: Set<VaultChip>, now: Long, recent: Map<String, Long> = emptyMap()): List<FieldRow> {
        val reused = if (VaultChip.REUSED in chips) PasswordHealth.reusedPrints(items) else emptySet()
        val q = query.trim().lowercase()
        val typeChips = chips.filter { it in FIELD_TYPES }.toSet()
        val itemChips = chips - typeChips - setOf(VaultChip.WEAK, VaultChip.REUSED, VaultChip.EXPIRING)
        return items.filter { i -> itemChips.all { c -> itemHas(i, c, now, recent, reused) } }.flatMap { i ->
            i.allFields().filter { (s, f) ->
                (f.type.hidden || f.type == FieldType.FILE || (VaultChip.EXPIRING in chips && VaultExpiry.isExpiryField(f))) &&
                    typeChips.all { fieldIs(f, it) } &&
                    (VaultChip.WEAK !in chips || (f.type == FieldType.PASSWORD && PasswordHealth.weak(f.value))) &&
                    (VaultChip.REUSED !in chips || (f.type == FieldType.PASSWORD && f.value.isNotEmpty() && PasswordHealth.print(f.value) in reused)) &&
                    (VaultChip.EXPIRING !in chips || (VaultExpiry.isExpiryField(f) && (f.value.toLongOrNull()?.let { it - now <= 60 * 86_400_000L } == true))) &&
                    (q.isEmpty() || listOf(i.title, s?.title.orEmpty(), f.label, f.labelKey.orEmpty()).any { it.lowercase().contains(q) })
            }.map { (s, f) -> FieldRow(i, s, f) }
        }
    }

    private val FIELD_TYPES = setOf(VaultChip.PASSWORD, VaultChip.PIN, VaultChip.SECRET, VaultChip.OTP, VaultChip.URL)

    private fun fieldIs(f: SecretField, c: VaultChip): Boolean = when (c) {
        VaultChip.PASSWORD -> f.type == FieldType.PASSWORD
        VaultChip.PIN -> f.type == FieldType.PIN
        VaultChip.SECRET -> f.type == FieldType.SECRET
        VaultChip.OTP -> f.type == FieldType.OTP
        VaultChip.URL -> f.type == FieldType.URL
        else -> true
    }

    private fun itemHas(i: SecretItem, c: VaultChip, now: Long, recent: Map<String, Long>, reused: Set<String>): Boolean {
        val fields = i.allFields().map { it.second }
        return when (c) {
            VaultChip.PASSWORD, VaultChip.PIN, VaultChip.SECRET, VaultChip.OTP -> fields.any { fieldIs(it, c) && it.value.isNotEmpty() }
            VaultChip.URL -> fields.any { it.type == FieldType.URL && it.value.isNotBlank() }
            VaultChip.SIGNING -> i.templateEnum == SecretTemplate.SIGNING_KEY || i.sections.any { it.templateEnum.isSigning }
            VaultChip.CARD -> i.templateEnum == SecretTemplate.BANK_CARD
            VaultChip.WIFI -> i.templateEnum == SecretTemplate.WIFI
            VaultChip.NOTE -> i.templateEnum == SecretTemplate.SECURE_NOTE || i.notes.isNotBlank()
            VaultChip.FAVORITE -> i.favorite
            VaultChip.WEAK -> fields.any { it.type == FieldType.PASSWORD && PasswordHealth.weak(it.value) }
            VaultChip.REUSED -> fields.any { it.type == FieldType.PASSWORD && it.value.isNotEmpty() && PasswordHealth.print(it.value) in reused }
            VaultChip.OLD -> PasswordHealth.old(i, now)
            VaultChip.EXPIRING -> VaultExpiry.soon(i, now)
            VaultChip.RECENT -> i.id in recent
        }
    }

    private fun sorted(l: List<SecretItem>, sort: VaultSort, recent: Map<String, Long>): List<SecretItem> = when (sort) {
        VaultSort.NAME -> l.sortedWith(compareByDescending<SecretItem> { it.favorite }.thenBy { it.title.lowercase() })
        VaultSort.CHANGED -> l.sortedByDescending { it.updatedAt }
        VaultSort.USED -> l.sortedByDescending { recent[it.id] ?: 0L }
    }
}

/** Copy-ready text for a signing key: keystore.properties, Gradle signingConfigs, GitHub Actions secrets. Pure. */
object SigningSnippets {
    fun keystoreProperties(file: String, storePassword: String, alias: String, keyPassword: String): String =
        "storeFile=$file\nstorePassword=$storePassword\nkeyAlias=$alias\nkeyPassword=$keyPassword\n"

    fun gradle(): String = """
        |signingConfigs {
        |    create("release") {
        |        val p = java.util.Properties().apply { load(rootProject.file("keystore.properties").inputStream()) }
        |        storeFile = file(p["storeFile"] as String)
        |        storePassword = p["storePassword"] as String
        |        keyAlias = p["keyAlias"] as String
        |        keyPassword = p["keyPassword"] as String
        |    }
        |}
    """.trimMargin()

    /** The names and values to paste into GitHub → Settings → Secrets → Actions. */
    fun githubSecrets(base64: String, storePassword: String, alias: String, keyPassword: String): String =
        "KEYSTORE_BASE64=$base64\nKEYSTORE_PASSWORD=$storePassword\nKEY_ALIAS=$alias\nKEY_PASSWORD=$keyPassword\n"

    /** Android cannot open JKS keystores: this converts one to PKCS12 on a computer. */
    fun jksToPkcs12(name: String): String {
        val base = name.substringBeforeLast('.')
        return "keytool -importkeystore -srckeystore $name -destkeystore $base.p12 -deststoretype pkcs12"
    }
}
