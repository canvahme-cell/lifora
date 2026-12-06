package com.lifora.core.model.finance

/**
 * Bangladesh personal income tax, an estimate with the income year 2024-25 rules (they change every budget; check
 * with NBR or a tax adviser). Amounts in minor units (paisa).
 */
object BdTax {
    enum class Payer { GENERAL, WOMAN_OR_SENIOR, DISABLED, FREEDOM_FIGHTER }
    enum class Area { DHAKA_CTG_CITY, OTHER_CITY, ELSEWHERE }

    data class Result(val income: Long, val taxFree: Long, val grossTax: Long, val rebate: Long, val minimum: Long, val payable: Long)

    private const val TK = 100L

    fun threshold(p: Payer): Long = when (p) {
        Payer.GENERAL -> 350_000 * TK
        Payer.WOMAN_OR_SENIOR -> 400_000 * TK
        Payer.DISABLED -> 475_000 * TK
        Payer.FREEDOM_FIGHTER -> 500_000 * TK
    }

    fun minimum(a: Area): Long = when (a) {
        Area.DHAKA_CTG_CITY -> 5_000 * TK
        Area.OTHER_CITY -> 4_000 * TK
        Area.ELSEWHERE -> 3_000 * TK
    }

    /** [investment] counts for the rebate: the least of 3% of taxable income, 15% of investment, ৳10 lakh. */
    fun estimate(income: Long, payer: Payer, area: Area, investment: Long): Result {
        val free = threshold(payer)
        var left = (income - free).coerceAtLeast(0)
        var tax = 0L
        for ((size, rate) in listOf(100_000 * TK to 5, 400_000 * TK to 10, 500_000 * TK to 15, 500_000 * TK to 20, 2_000_000 * TK to 25, Long.MAX_VALUE to 30)) {
            val part = minOf(left, size)
            tax += part * rate / 100
            left -= part
            if (left <= 0) break
        }
        val rebate = minOf(income * 3 / 100, investment * 15 / 100, 1_000_000 * TK).coerceAtLeast(0).coerceAtMost(tax)
        val afterRebate = tax - rebate
        val min = if (income > free) minimum(area) else 0
        return Result(income, free, tax, rebate, min, maxOf(afterRebate, min))
    }
}

/** Known paid services, to spot subscriptions among payments and bills. */
object Subscriptions {
    private val KNOWN = listOf(
        "netflix", "spotify", "youtube premium", "youtube music", "google one", "google storage", "icloud", "apple", "chatgpt", "openai", "claude",
        "hoichoi", "chorki", "bongo", "toffee", "binge", "amazon prime", "prime video", "disney", "hotstar", "zee5", "deezer", "canva", "microsoft 365",
        "office 365", "adobe", "dropbox", "notion", "linkedin premium", "tinder", "duolingo",
    )

    fun isSubscription(name: String): Boolean = name.lowercase().let { n -> KNOWN.any { it in n } || "subscription" in n || "সাবস্ক্রিপশন" in n }

    /** Yearly cost of a repeating payment. */
    fun yearly(amount: Long, rule: RepeatRule, every: Int): Long {
        val n = every.coerceAtLeast(1)
        return when (rule) {
            RepeatRule.DAILY -> amount * 365 / n
            RepeatRule.WEEKLY -> amount * 52 / n
            RepeatRule.MONTHLY -> amount * 12 / n
            RepeatRule.YEARLY -> amount / n
        }
    }
}

/** "Pay yourself first": a share of each income goes to savings before spending. */
object PayFirst {
    data class Month(val income: Long, val target: Long, val saved: Long) {
        val left: Long get() = (target - saved).coerceAtLeast(0)
        val done: Boolean get() = target > 0 && saved >= target
    }

    fun month(income: Long, percent: Int, saved: Long): Month = Month(income, income * percent.coerceIn(0, 90) / 100, saved)
}
