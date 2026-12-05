package com.lifora.core.model.secrets

/**
 * Reads password exports (Google Password Manager / Chrome: name,url,username,password,note; also Firefox,
 * Bitwarden, 1Password and most others with similar column names) into vault logins.
 */
object PasswordImport {
    /** RFC 4180 CSV: quoted fields, doubled quotes, commas and line breaks inside quotes. */
    fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        val s = text.removePrefix("﻿")
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row += field.toString(); field.clear() }
                '\r' -> Unit
                '\n' -> { row += field.toString(); field.clear(); if (row.any { it.isNotEmpty() }) rows += row; row = ArrayList() }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row += field.toString(); if (row.any { it.isNotEmpty() }) rows += row }
        return rows
    }

    data class Entry(val title: String, val url: String, val username: String, val password: String, val note: String)

    private val NAME = listOf("name", "title", "account", "site")
    private val URL = listOf("url", "login_uri", "website", "web site", "origin", "uri")
    private val USER = listOf("username", "login_username", "login", "user", "email", "user name")
    private val PASS = listOf("password", "login_password", "pass")
    private val NOTE = listOf("note", "notes", "comment", "extra")

    /** Null when the file has no password column (not a password export). */
    fun entries(text: String): List<Entry>? {
        val rows = parseCsv(text)
        if (rows.size < 1) return null
        val header = rows.first().map { it.trim().lowercase() }
        fun col(names: List<String>) = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } }
        val p = col(PASS) ?: return null
        val n = col(NAME)
        val u = col(URL)
        val us = col(USER)
        val no = col(NOTE)
        return rows.drop(1).mapNotNull { r ->
            fun at(i: Int?) = i?.let { r.getOrNull(it) }.orEmpty().trim()
            val pass = r.getOrNull(p).orEmpty()
            val user = at(us)
            if (pass.isEmpty() && user.isEmpty()) return@mapNotNull null
            Entry(at(n), at(u), user, pass, at(no))
        }
    }

    /** "android://hash@com.bkash.customerapp/" → "androidapp://com.bkash.customerapp" so autofill can match the app. */
    fun normalizeUrl(url: String): String {
        if (url.startsWith("android://")) {
            val pkg = url.substringAfter('@', "").trim('/')
            if (pkg.isNotEmpty()) return "androidapp://$pkg"
        }
        return url
    }

    fun title(e: Entry): String = e.title.ifBlank {
        val u = normalizeUrl(e.url)
        if (u.startsWith("androidapp://")) u.removePrefix("androidapp://") else AutofillMatch.host(u) ?: u.ifBlank { e.username }
    }
}
