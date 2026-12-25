package com.lifora.core.model.secrets

import com.lifora.core.model.smart.BanglaLatin
import com.lifora.core.model.smart.Names
import com.lifora.core.model.smart.SecretDraft
import com.lifora.core.model.smart.SecretFieldDraft
import java.time.LocalDate
import java.time.ZoneId

/** Where in the Vault a login goes. [item] null: a new entry. [part] says which part of the entry. */
data class VaultSpot(val item: String?, val part: Part) {
    sealed interface Part {
        /** The entry's own fields. */
        data object Own : Part
        data object New : Part
        data class Existing(val sectionId: String) : Part
    }
}

/**
 * Finds the place for a login in the unlocked Vault and puts it there. It runs only on the phone, after the user has
 * unlocked the Vault: the AI that arranged the login never learns what is in it. Pure; nothing is saved here.
 */
object VaultPlacer {
    /** [ask]: several entries fit equally (or only loosely), so the user has to say. */
    data class Suggestion(val spot: VaultSpot, val ask: Boolean)

    /** How one field of the login changes the entry. [fieldId] is its field afterwards; [before] the other value it had. */
    data class Change(val index: Int, val fieldId: String, val before: String?)

    data class Placed(val item: SecretItem, val sectionId: String?, val changes: List<Change>)

    private val keyTypes: Map<String, FieldType> = (SecretTemplate.entries.flatMap { it.fields } + SectionTemplate.entries.flatMap { it.fields }).filter { it.second != FieldType.FILE }.reversed().toMap()

    /** Every built-in field name, for the AI to label what it heard. */
    val keyNames: List<String> = keyTypes.keys.sorted()

    /** The parts a project can have. */
    fun sectionFor(d: SecretDraft): SectionTemplate = d.section ?: when (d.template) {
        SecretTemplate.API_KEY -> SectionTemplate.API_KEYS
        SecretTemplate.DATABASE -> SectionTemplate.DATABASE
        SecretTemplate.SERVER -> SectionTemplate.HOSTING
        SecretTemplate.DOMAIN_HOSTING -> SectionTemplate.DOMAIN
        SecretTemplate.SIGNING_KEY -> SectionTemplate.UPLOAD_KEY
        else -> SectionTemplate.CUSTOM
    }

    /** It belongs to a project of the user's, as one part of it (and is not the project itself). */
    fun inProject(d: SecretDraft): Boolean = d.project.isNotBlank() && (d.section != null || d.template != SecretTemplate.APP_PROJECT)

    private fun layout(d: SecretDraft) = if (inProject(d)) sectionFor(d).fields else d.template.fields

    /**
     * [d] with its facts as fields: who gave it, and an empty place for the secret itself when it was not said, so the
     * user can paste it.
     */
    fun complete(d: SecretDraft): SecretDraft {
        val layout = layout(d)
        var fields = d.fields.map { f ->
            val key = f.label.trim().lowercase().replace(' ', '_')
            // A name from the list has the type that belongs to it.
            keyTypes[key]?.let { f.copy(label = key, type = if (f.type.hidden && !it.hidden) f.type else it) } ?: f
        }
        if (d.service.isNotBlank() && layout.any { it.first == "provider" } && fields.none { it.label == "provider" }) fields = listOf(SecretFieldDraft(FieldType.TEXT, "provider", d.service)) + fields
        if (fields.none { it.type.hidden }) layout.firstOrNull { it.second.hidden }?.let { (key, type) -> fields = fields + SecretFieldDraft(type, key, "") }
        return d.copy(fields = fields)
    }

    /** The user's entries [d] could belong to, best first. */
    fun candidates(d: SecretDraft, items: List<SecretItem>): List<Pair<SecretItem, Int>> {
        val name = d.project.ifBlank { d.title }
        val list = items.filter { it.kind == ItemKind.ITEM }
        val byName = list.map { it to Names.closeness(name, it.title) }.filter { it.second > 0 }
        if (d.project.isNotBlank()) return byName.sortedByDescending { it.second }
        // Standing on its own: the same service under another title counts too, a different sort of entry does not.
        val service = d.service.takeIf { it.isNotBlank() }?.let { s -> list.map { it to Names.closeness(s, it.title) }.filter { it.second > 0 } }.orEmpty()
        return (byName + service).groupBy { it.first.id }.map { (_, l) -> l.maxBy { it.second } }.filter { (i, _) -> i.templateEnum == d.template || i.templateEnum == SecretTemplate.CUSTOM || d.template == SecretTemplate.CUSTOM }
            .filter { (i, _) -> !someoneElse(d, i.fields) }.sortedByDescending { it.second }
    }

    /** The same service, but another account: "Gmail" of someone else is its own entry. */
    private fun someoneElse(d: SecretDraft, fields: List<SecretField>): Boolean {
        val who = d.fields.filter { (it.type == FieldType.USERNAME || it.type == FieldType.EMAIL || it.type == FieldType.PHONE) && it.value.isNotBlank() && !it.label.startsWith("recovery") }
        return who.any { w -> fields.filter { it.type == w.type && it.value.isNotBlank() && it.labelKey?.startsWith("recovery") != true }.let { l -> l.isNotEmpty() && l.none { it.value.trim().equals(w.value.trim(), ignoreCase = true) } } }
    }

    fun suggest(d: SecretDraft, items: List<SecretItem>): Suggestion {
        // "Another one": never put into the one that is there.
        if (d.separate && !inProject(d)) return Suggestion(VaultSpot(null, VaultSpot.Part.Own), false)
        val c = candidates(d, items)
        val best = c.filter { it.second == c.first().second }
        if (best.isEmpty()) return Suggestion(VaultSpot(null, if (inProject(d)) VaultSpot.Part.New else VaultSpot.Part.Own), false)
        return Suggestion(VaultSpot(best.first().first.id, part(d, best.first().first).first), best.size > 1 || best.first().second == 1)
    }

    /** The part of [item] that [d] goes in, and whether the user should confirm it. */
    fun part(d: SecretDraft, item: SecretItem): Pair<VaultSpot.Part, Boolean> {
        if (!inProject(d)) return VaultSpot.Part.Own to false
        if (d.separate) return VaultSpot.Part.New to false
        d.into.takeIf { it.isNotBlank() }?.let { name -> item.sections.filter { Names.closeness(name, it.title) == 4 } }?.singleOrNull()?.let { return VaultSpot.Part.Existing(it.id) to false }
        val t = sectionFor(d)
        fun about(word: String, s: SecretSection) = word.isNotBlank() && (Names.closeness(word, s.title) > 0 || s.fields.any { it.labelKey == "provider" && Names.closeness(word, it.value) > 0 })
        val sort = item.sections.filter { it.templateEnum == t && !someoneElse(d, it.fields) }
        val fit = when {
            // The purpose tells two keys of one service apart.
            d.purpose.isNotBlank() -> sort.filter { Names.closeness(d.purpose, it.title) > 0 && (d.service.isBlank() || about(d.service, it)) }
            d.service.isNotBlank() -> sort.filter { about(d.service, it) }
            else -> sort.filter { Names.closeness(d.title, it.title) >= 2 || (t != SectionTemplate.CUSTOM && t != SectionTemplate.API_KEYS) }
        }
        if (fit.isEmpty()) return VaultSpot.Part.New to false
        return VaultSpot.Part.Existing(fit.first().id) to (fit.size > 1)
    }

    /**
     * Puts [d] into [items] at [spot]. A field that already has another value gets the new one, unless its index is in
     * [keep]; a value that was not said never empties a field. [newId] makes ids.
     */
    fun put(d: SecretDraft, spot: VaultSpot, items: List<SecretItem>, keep: Set<Int> = emptySet(), newId: () -> String): Placed {
        fun blank(l: List<Pair<String, FieldType>>) = l.map { (k, t) -> SecretField(newId(), labelKey = k, type = t) }
        val project = inProject(d)
        var item = items.firstOrNull { it.id == spot.item } ?: (if (project) SecretTemplate.APP_PROJECT else d.template).let { t ->
            SecretItem(id = newId(), template = t.name, title = (if (d.project.isNotBlank()) d.project else d.title).trim(), fields = blank(t.fields))
        }
        val section = when (val p = spot.part) {
            VaultSpot.Part.Own -> null
            VaultSpot.Part.New -> null
            is VaultSpot.Part.Existing -> item.sections.firstOrNull { it.id == p.sectionId }
        } ?: if (spot.part == VaultSpot.Part.Own) null else sectionFor(d).let { t -> SecretSection(newId(), title(d), t.name, blank(t.fields)) }

        val fields = (section?.fields ?: item.fields).toMutableList()
        val taken = HashSet<String>()
        val changes = d.fields.mapIndexedNotNull { i, f ->
            val value = valueFor(f)
            if (value.isEmpty() && !f.type.hidden) return@mapIndexedNotNull null
            var at = indexFor(f, fields, taken)
            if (at < 0) {
                fields += SecretField(newId(), labelKey = f.label.takeIf { it in keyTypes }, label = f.label.takeIf { it !in keyTypes }.orEmpty(), type = f.type)
                at = fields.lastIndex
            }
            val old = fields[at]
            taken += old.id
            if (value.isNotEmpty() && i !in keep) fields[at] = old.copy(value = value)
            Change(i, old.id, old.value.takeIf { it.isNotBlank() && value.isNotEmpty() && it != value })
        }
        val note = d.note.trim()
        if (section != null) {
            if (note.isNotEmpty() && fields.none { it.value == note }) {
                val at = fields.indexOfFirst { it.labelKey == "note" && it.value.isBlank() }
                if (at >= 0) fields[at] = fields[at].copy(value = note) else fields += SecretField(newId(), labelKey = "note", type = FieldType.MULTILINE, value = note)
            }
            val s = section.copy(fields = fields)
            item = item.copy(sections = if (item.sections.any { it.id == s.id }) item.sections.map { if (it.id == s.id) s else it } else item.sections + s)
        } else {
            item = item.copy(fields = fields, notes = if (note.isEmpty() || note in item.notes) item.notes else (item.notes + "\n" + note).trim())
        }
        return Placed(item, section?.id, changes)
    }

    /** What the part is called: the AI's title without the project's own name in front of it. */
    fun title(d: SecretDraft): String {
        val t = d.title.trim().removePrefix(d.project).trim(' ', '-', '–', '›', ':', '·')
        return t.ifEmpty { listOf(d.purpose, d.service).filter { it.isNotBlank() }.joinToString(" · ").ifEmpty { d.title.trim() } }
    }

    private fun valueFor(f: SecretFieldDraft): String {
        val v = f.value.trim()
        if (f.type != FieldType.DATE || v.isEmpty() || v.toLongOrNull()?.let { it > 100_000_000 } == true) return v
        return runCatching { LocalDate.parse(BanglaLatin.digitsToAscii(v)) }.getOrNull()?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()?.toString().orEmpty()
    }

    /** The field that [f] is about: by its name, else the first one of the same sort when [f] has no name of its own. */
    private fun indexFor(f: SecretFieldDraft, fields: List<SecretField>, taken: Set<String>): Int {
        fun find(ok: (SecretField) -> Boolean) = fields.indexOfFirst { it.id !in taken && it.type != FieldType.FILE && ok(it) }
        val label = f.label.trim()
        find { it.labelKey == label }.let { if (it >= 0) return it }
        find { it.labelKey == null && Names.closeness(it.label, label) >= 3 }.let { if (it >= 0) return it }
        val plain = label.isEmpty() || label.lowercase() in setOf("key", "secret", "text", f.type.name.lowercase())
        // "email" said for a "username" login, or a password for the part's one password field ("keystore_password").
        return if (plain) find { it.type == f.type && it.value.isBlank() }.let { if (it >= 0) it else find { x -> x.type == f.type } } else -1
    }
}
