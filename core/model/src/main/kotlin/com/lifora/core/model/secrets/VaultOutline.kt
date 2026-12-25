package com.lifora.core.model.secrets

import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.SecretDetect
import com.lifora.core.model.smart.SecretDraft
import kotlinx.serialization.Serializable

/**
 * What the AI may know of the Vault: the names of the entries and of their parts, which built-in places in them are filled,
 * and the harmless facts in [OPEN] places (website, package, repository, provider…). Never a password, key, PIN, user name,
 * email, phone or card number, a note, or a field the user named themself. It is made while the Vault is open.
 */
@Serializable
data class VaultOutline(val entries: List<Entry> = emptyList()) {
    @Serializable
    data class Part(val title: String, val template: String, val filled: List<String> = emptyList(), val empty: List<String> = emptyList(), val facts: Map<String, String> = emptyMap())

    @Serializable
    data class Entry(val title: String, val template: String, val filled: List<String> = emptyList(), val parts: List<Part> = emptyList(), val facts: Map<String, String> = emptyMap()) {
        /** One of the user's projects, rather than a single login. */
        val project: Boolean get() = template == SecretTemplate.APP_PROJECT.name || parts.isNotEmpty()
    }

    val names: List<String> get() = entries.map { it.title }

    /** The entry and part [d] would go to, as far as names tell. The real place is found in the open Vault. */
    data class Found(val entry: String, val part: String?)

    fun find(d: SecretDraft): Found? {
        val items = entries.mapIndexed { i, e -> SecretItem("$i", template = e.template, title = e.title, sections = e.parts.mapIndexed { j, p -> SecretSection("$i-$j", p.title, p.template, p.facts.map { (k, v) -> SecretField(k, labelKey = k, value = v) }) }) }
        val best = VaultPlacer.suggest(d, items)
        val item = items.firstOrNull { it.id == best.spot.item }?.takeIf { !best.ask } ?: return null
        return Found(item.title, (best.spot.part as? VaultSpot.Part.Existing)?.let { p -> item.sections.firstOrNull { it.id == p.sectionId }?.title })
    }

    /** The project that [said] names, by its sound ("লাইফোরার" is Lifora). Loose words in common are not enough. */
    fun namedIn(said: String): Entry? {
        val words = said.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
        return entries.filter { it.project && Names.skeleton(it.title).length >= 3 }.firstOrNull { e ->
            val n = e.title.trim().split(Regex("\\s+")).size
            // Speech may also write one name as two words ("লাইফ ওরা").
            (words.windowed(n) + words.windowed(n + 1)).any { Names.closeness(it.joinToString(" "), e.title) >= 2 }
        }
    }

    /** One line for each entry, for the AI. */
    fun lines(): List<String> = entries.take(120).map { e ->
        fun places(filled: List<String>, empty: List<String>, facts: Map<String, String>) = listOfNotNull(facts.takeIf { it.isNotEmpty() }?.entries?.joinToString(", ") { (k, v) -> "$k = $v" }, filled.takeIf { it.isNotEmpty() }?.let { "filled: " + it.joinToString(" ") }, empty.takeIf { it.isNotEmpty() }?.let { "empty: " + it.joinToString(" ") }).joinToString("; ")
        "\"${e.title}\" ${e.template}" + places(emptyList(), emptyList(), e.facts).let { if (it.isEmpty()) "" else " ($it)" } + (if (e.parts.isEmpty()) "" else ", parts: " + e.parts.joinToString(" | ") { p -> "\"${p.title}\" ${p.template}" + places(p.filled, p.empty, p.facts).let { if (it.isEmpty()) "" else " ($it)" } })
    }

    companion object {
        /** Places whose content is no secret and tells what an entry is about. */
        private val OPEN = setOf("provider", "service", "platform", "package_or_url", "bundle_id", "repository", "website", "domain", "registrar", "hosting", "database", "db_type", "store_listing")

        /** [value] without anything that could open a door: no log-in part, no question part, and nothing at all when it holds a key. */
        private fun fact(value: String): String? = value.trim().substringBefore('?').substringBefore('#').trim().take(100).takeIf { v -> v.isNotEmpty() && '\n' !in v && shown(v) != null && v.split('/', ' ', '=').none { SecretDetect.looksLikeKey(it) } }

        private fun facts(l: List<SecretField>): Map<String, String> = l.filter { !it.type.hidden && it.labelKey in OPEN }.mapNotNull { f -> fact(f.value)?.let { f.labelKey!! to it } }.toMap()

        /** A name that could itself be private (an address, a number, a key) is left out. */
        private fun shown(name: String): String? = name.trim().take(60).takeIf { n -> n.isNotEmpty() && '@' !in n && !Regex("\\p{Nd}[\\p{Nd} -]{5,}").containsMatchIn(n) && n.split(Regex("\\s+")).none { SecretDetect.looksLikeKey(it) } }

        fun of(items: List<SecretItem>): VaultOutline = VaultOutline(
            items.filter { it.kind == ItemKind.ITEM }.sortedByDescending { it.updatedAt }.mapNotNull { i ->
                fun keys(l: List<SecretField>, filled: Boolean) = l.filter { it.labelKey != null && it.value.isNotBlank() == filled }.mapNotNull { it.labelKey }.distinct()
                Entry(shown(i.title) ?: return@mapNotNull null, i.templateEnum.name, keys(i.fields, true), facts = facts(i.fields), parts = i.sections.mapNotNull { s -> shown(s.title)?.let { Part(it, s.templateEnum.name, keys(s.fields, true) - facts(s.fields).keys, keys(s.fields, false), facts(s.fields)) } })
            },
        )
    }
}
