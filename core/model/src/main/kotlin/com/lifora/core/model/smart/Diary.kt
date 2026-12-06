package com.lifora.core.model.smart

import java.time.LocalDate

/**
 * One spoken (or typed) sentence with several things in it: "আজ ৫০০ টাকা বাজার, কাল ১০টায় ডাক্তার" becomes an expense
 * and a task. Split only when every part clearly stands on its own (an amount, a date or time, task or loan words),
 * so an ordinary list ("চাল, ডাল আর তেল আনতে হবে") stays one note.
 */
object Diary {
    private val SPLIT = Regex("""\s*(?:[।;\n]|\.\s|,\s*|\s+আর\s+|\s+এবং\s+|\s+তারপর\s+|\s+and\s+|\s+then\s+)\s*""")
    private val STRONG = setOf(ReasonCode.TASK_WORDS, ReasonCode.LOAN_WORDS, ReasonCode.COMMAND, ReasonCode.MONEY_SMS, ReasonCode.SPENT_WORDS, ReasonCode.EARNED_WORDS)

    fun split(text: String, today: LocalDate = LocalDate.now()): List<String> {
        val parts = text.trim().split(SPLIT).map { it.trim().trimEnd('.', ',') }.filter { it.count(Char::isLetterOrDigit) >= 2 }
        if (parts.size < 2) return listOf(text.trim())
        val stands = parts.all { p ->
            val x = SmartRules.extract(p, today)
            x.amountMinor != null || x.date != null || x.time != null || x.reasons.any { it.code in STRONG }
        }
        return if (stands) parts else listOf(text.trim())
    }
}
