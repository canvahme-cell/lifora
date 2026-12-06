package com.lifora.core.model.finance

import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** One line read from a bank or mobile-wallet statement. */
data class StatementRow(val date: LocalDate, val description: String, val amountMinor: Long, val incoming: Boolean)

/**
 * Reads bank statements: CSV / TSV exports (any column order; finds the date, description and debit/credit or amount
 * columns by their headings) and the text of a PDF statement (one transaction per line: a date, words, amounts).
 */
object Statement {
    private val FORMATS: List<DateTimeFormatter> = listOf(
        "d/M/yyyy", "d-M-yyyy", "d.M.yyyy", "yyyy-M-d", "yyyy/M/d", "d-MMM-yyyy", "d MMM yyyy", "d-MMM-yy", "d MMM yy", "d/M/yy", "d-M-yy", "MMM d, yyyy",
    ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }

    fun date(text: String): LocalDate? {
        val t = text.trim().replace(Regex("\\s+"), " ").substringBefore(' ').let { if (Regex("[A-Za-z]").containsMatchIn(text) && text.trim().count { it == ' ' } in 1..2) text.trim() else it }
        for (f in FORMATS) runCatching { return LocalDate.parse(t, f) }
        for (f in FORMATS) runCatching { return LocalDate.parse(text.trim(), f) }
        return null
    }

    /** "1,234.50", "(500)", "500 Dr", "-75" → minor units (always positive) and whether it was marked negative. */
    fun amount(text: String): Pair<Long, Boolean>? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val negative = t.startsWith("-") || (t.startsWith("(") && t.endsWith(")")) || t.endsWith("Dr", true) || t.endsWith("DR")
        val digits = t.replace(Regex("[^0-9.]"), "")
        if (digits.isEmpty() || digits == ".") return null
        val v = runCatching { BigDecimal(digits) }.getOrNull() ?: return null
        val minor = v.movePointRight(2).toLong()
        return if (minor == 0L) null else minor to negative
    }

    /** Splits one CSV line, keeping quoted commas. */
    fun split(line: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var q = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && q && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                c == '"' -> q = !q
                c == sep && !q -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    fun csv(text: String): List<StatementRow> {
        val lines = text.removePrefix("﻿").lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val sep = listOf(',', ';', '\t', '|').maxBy { s -> lines.take(10).sumOf { l -> l.count { it == s } } }
        val rows = lines.map { split(it, sep) }
        val headerAt = rows.indexOfFirst { r -> r.any { h -> h.contains("date", true) || h.contains("তারিখ") } }.takeIf { it >= 0 } ?: return emptyList()
        val h = rows[headerAt].map { it.lowercase() }
        // Keys in order of preference; short ones ("dr", "cr", "in") only as whole words, so "description" is not "cr".
        fun col(vararg keys: String): Int {
            for (k in keys) {
                val i = h.indexOfFirst { c -> if (k.length <= 3) c.split(Regex("[^\\p{L}]+")).contains(k) else c.contains(k) }
                if (i >= 0) return i
            }
            return -1
        }
        val dateCol = col("date", "তারিখ")
        val descCol = col("description", "narration", "particular", "details", "remarks", "বিবরণ", "transaction")
        val debitCol = col("debit", "withdraw", "dr", "out", "খরচ", "উত্তোলন")
        val creditCol = col("credit", "deposit", "cr", "in", "জমা")
        val amountCol = col("amount", "টাকা")
        val typeCol = col("type", "dr/cr")
        return rows.drop(headerAt + 1).mapNotNull { r ->
            val d = r.getOrNull(dateCol)?.let(::date) ?: return@mapNotNull null
            val desc = if (descCol >= 0) r.getOrNull(descCol).orEmpty() else r.filterIndexed { i, _ -> i != dateCol }.firstOrNull { amount(it) == null }.orEmpty()
            val debit = if (debitCol >= 0 && debitCol != creditCol) r.getOrNull(debitCol)?.let(::amount) else null
            val credit = if (creditCol >= 0 && creditCol != debitCol) r.getOrNull(creditCol)?.let(::amount) else null
            when {
                debit != null -> StatementRow(d, desc, debit.first, false)
                credit != null -> StatementRow(d, desc, credit.first, true)
                amountCol >= 0 -> r.getOrNull(amountCol)?.let(::amount)?.let { (v, neg) ->
                    val t = r.getOrNull(typeCol).orEmpty().lowercase()
                    val incoming = when {
                        t.startsWith("cr") || t.contains("credit") || t.contains("in") -> true
                        t.startsWith("dr") || t.contains("debit") || t.contains("out") -> false
                        else -> !neg
                    }
                    StatementRow(d, desc, v, incoming)
                }
                else -> null
            }
        }
    }

    private val TEXT_LINE = Regex("""^\s*(\d{1,2}[/\-. ](?:\d{1,2}|[A-Za-z]{3})[/\-. ]\d{2,4})\s+(.+?)\s+([\d,]+\.\d{2})(?:\s*(Dr|Cr|DR|CR))?(?:\s+([\d,]+\.\d{2})(?:\s*(Dr|Cr|DR|CR))?)?\s*$""")

    /**
     * Statement text (e.g. read from a PDF): lines that start with a date and end with an amount (and maybe a balance).
     * Money in or out is taken from "Cr"/"Dr", from words like deposit / salary / received, or from the balance going up.
     */
    fun text(text: String): List<StatementRow> {
        var lastBalance: Long? = null
        return text.lines().mapNotNull { line ->
            val m = TEXT_LINE.find(line) ?: return@mapNotNull null
            val d = date(m.groupValues[1]) ?: return@mapNotNull null
            val desc = m.groupValues[2].trim()
            if (Regex("opening balance|closing balance|balance b/?f|brought forward|carried forward", RegexOption.IGNORE_CASE).containsMatchIn(desc)) {
                lastBalance = amount(m.groupValues[5].ifEmpty { m.groupValues[3] })?.first
                return@mapNotNull null
            }
            val amt = amount(m.groupValues[3])?.first ?: return@mapNotNull null
            val mark = m.groupValues[4]
            val balance = m.groupValues[5].takeIf { it.isNotEmpty() }?.let { amount(it)?.first }
            val incoming = when {
                mark.equals("cr", true) -> true
                mark.equals("dr", true) -> false
                balance != null && lastBalance != null -> balance > lastBalance!!
                Regex("deposit|salary|received|credit|refund|cash in|জমা", RegexOption.IGNORE_CASE).containsMatchIn(desc) -> true
                else -> false
            }
            if (balance != null) lastBalance = balance
            StatementRow(d, desc, amt, incoming)
        }
    }

    /** Rows that are already in the app: same day (±1), same amount, same direction. */
    fun duplicates(rows: List<StatementRow>, existing: List<Transaction>, accountId: String, zone: java.time.ZoneId): Set<Int> {
        val mine = existing.filter { it.accountId == accountId || it.toAccountId == accountId }
            .map { Triple(java.time.Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate(), it.amountMinor, FinanceMath.accountEffect(it, accountId) > 0) }
            .toMutableList()
        return rows.indices.filter { i ->
            val r = rows[i]
            val hit = mine.indexOfFirst { (d, a, inc) -> a == r.amountMinor && inc == r.incoming && kotlin.math.abs(d.toEpochDay() - r.date.toEpochDay()) <= 1 }
            if (hit >= 0) { mine.removeAt(hit); true } else false
        }.toSet()
    }
}
