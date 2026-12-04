package com.lifora.core.model.secrets

/** Finds vault logins for an app or website, for Android autofill. Pure logic, unit tested. */
object AutofillMatch {
    private val COMMON = setOf("com", "org", "net", "android", "app", "apps", "mobile", "www", "m", "co", "io", "bd", "in", "client", "lite")

    fun username(item: SecretItem): String? =
        item.fields.firstOrNull { it.type == FieldType.USERNAME && it.value.isNotBlank() }?.value
            ?: item.fields.firstOrNull { it.type == FieldType.EMAIL && it.value.isNotBlank() }?.value
            ?: item.fields.firstOrNull { it.type == FieldType.PHONE && it.value.isNotBlank() }?.value

    fun password(item: SecretItem): String? =
        item.fields.firstOrNull { (it.type == FieldType.PASSWORD || it.type == FieldType.PIN) && it.value.isNotBlank() }?.value

    /** "https://accounts.google.com/login" → "accounts.google.com". */
    fun host(url: String): String? {
        val t = url.trim().lowercase().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':')
        return t.removePrefix("www.").takeIf { it.contains('.') }
    }

    /** "accounts.google.com" → "google.com" (good enough for common sites; "x.com.bd" keeps three parts). */
    fun baseDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotEmpty() }
        if (parts.size <= 2) return parts.joinToString(".")
        val secondLevel = parts[parts.size - 2] in setOf("com", "co", "org", "net", "gov", "edu", "ac")
        return parts.takeLast(if (secondLevel) 3 else 2).joinToString(".")
    }

    private fun tokens(s: String): Set<String> = s.lowercase().split('.', '-', '_', ' ', '/').filter { it.length >= 3 && it !in COMMON }.toSet()

    /** Score > 0 means the item belongs to this app / site. */
    fun score(item: SecretItem, packageName: String?, webDomain: String?): Int {
        if (password(item) == null && username(item) == null) return 0
        var score = 0
        val hosts = item.fields.filter { it.type == FieldType.URL }.mapNotNull { host(it.value) }
        val text = (item.title + " " + item.notes + " " + item.tags.joinToString(" ") + " " + item.fields.joinToString(" ") { if (it.type.hidden) "" else it.value }).lowercase()
        if (webDomain != null) {
            val wd = webDomain.lowercase().removePrefix("www.")
            if (hosts.any { it == wd }) score += 100
            else if (hosts.any { baseDomain(it) == baseDomain(wd) }) score += 60
            else if (tokens(baseDomain(wd)).any { it in tokens(item.title) }) score += 20
        }
        if (packageName != null) {
            val pkg = packageName.lowercase()
            if (text.contains(pkg)) score += 100
            val pt = tokens(pkg)
            if (pt.any { t -> hosts.any { h -> t in tokens(h) } }) score += 40
            if (pt.any { it in tokens(item.title) }) score += 30
        }
        return score
    }

    fun rank(items: List<SecretItem>, packageName: String?, webDomain: String?): List<SecretItem> =
        items.map { it to score(it, packageName, webDomain) }.filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<SecretItem, Int>> { it.second }.thenByDescending { it.first.favorite })
            .map { it.first }
}
