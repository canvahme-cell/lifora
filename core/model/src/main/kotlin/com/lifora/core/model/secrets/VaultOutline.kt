package com.lifora.core.model.secrets

import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.SecretDetect
import com.lifora.core.model.smart.SecretDraft
import kotlinx.serialization.Serializable

/**
 * What the AI may know of the Vault: the names of the entries and of their parts, and which built-in places in them are
 * filled. Never a value, a user name, a note or a name the user gave to a field. It is made while the Vault is open.
 */
@Serializable
data class VaultOutline(val entries: List<Entry> = emptyList()) {
    @Serializable
    data class Part(val title: String, val template: String, val filled: List<String> = emptyList(), val empty: List<String> = emptyList())

    @Serializable
    data class Entry(val title: String, val template: String, val filled: List<String> = emptyList(), val parts: List<Part> = emptyList()) {
        /** One of the user's projects, rather than a single login. */
        val project: Boolean get() = template == SecretTemplate.APP_PROJECT.name || parts.isNotEmpty()
    }

    val names: List<String> get() = entries.map { it.title }

    /** The entry and part [d] would go to, as far as names tell. The real place is found in the open Vault. */
    data class Found(val entry: String, val part: String?)

    fun find(d: SecretDraft): Found? {
        val items = entries.mapIndexed { i, e -> SecretItem("$i", template = e.template, title = e.title, sections = e.parts.mapIndexed { j, p -> SecretSection("$i-$j", p.title, p.template) }) }
        val best = VaultPlacer.suggest(d, items)
        val item = items.firstOrNull { it.id == best.spot.item }?.takeIf { !best.ask } ?: return null
        return Found(item.title, (best.spot.part as? VaultSpot.Part.Existing)?.let { p -> item.sections.firstOrNull { it.id == p.sectionId }?.title })
    }

    /** The project that [said] names, by its sound ("লাইফোরার" is Lifora). Loose words in common are not enough. */
    fun namedIn(said: String): Entry? {
        val words = said.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
        return entries.filter { it.project && Names.skeleton(it.title).length >= 3 }.firstOrNull { e ->
            words.windowed(e.title.trim().split(Regex("\\s+")).size).any { Names.closeness(it.joinToString(" "), e.title) >= 2 }
        }
    }

    /** One line for each entry, for the AI. */
    fun lines(): List<String> = entries.take(120).map { e ->
        fun places(filled: List<String>, empty: List<String>) = listOfNotNull(filled.takeIf { it.isNotEmpty() }?.let { "filled: " + it.joinToString(" ") }, empty.takeIf { it.isNotEmpty() }?.let { "empty: " + it.joinToString(" ") }).joinToString("; ")
        "\"${e.title}\" ${e.template}" + (if (e.parts.isEmpty()) "" else ", parts: " + e.parts.joinToString(" | ") { p -> "\"${p.title}\" ${p.template}" + places(p.filled, p.empty).let { if (it.isEmpty()) "" else " ($it)" } })
    }

    companion object {
        /** A name that could itself be private (an address, a number, a key) is left out. */
        private fun shown(name: String): String? = name.trim().take(60).takeIf { n -> n.isNotEmpty() && '@' !in n && !Regex("\\p{Nd}[\\p{Nd} -]{5,}").containsMatchIn(n) && n.split(Regex("\\s+")).none { SecretDetect.looksLikeKey(it) } }

        fun of(items: List<SecretItem>): VaultOutline = VaultOutline(
            items.filter { it.kind == ItemKind.ITEM }.sortedByDescending { it.updatedAt }.mapNotNull { i ->
                fun keys(l: List<SecretField>, filled: Boolean) = l.filter { it.labelKey != null && it.value.isNotBlank() == filled }.mapNotNull { it.labelKey }.distinct()
                Entry(shown(i.title) ?: return@mapNotNull null, i.templateEnum.name, keys(i.fields, true), i.sections.mapNotNull { s -> shown(s.title)?.let { Part(it, s.templateEnum.name, keys(s.fields, true), keys(s.fields, false)) } })
            },
        )
    }
}
