package com.lifora.core.model

data class Currency(val code: String, val symbol: String, val minorDigits: Int = 2)

object Currencies {
    const val BASE_CODE = "BDT"

    val all: List<Currency> = listOf(
        Currency("BDT", "৳"),
        Currency("USD", "$"),
        Currency("EUR", "€"),
        Currency("GBP", "£"),
        Currency("INR", "₹"),
        Currency("SAR", "﷼"),
        Currency("AED", "د.إ"),
        Currency("MYR", "RM"),
        Currency("SGD", "S$"),
        Currency("QAR", "﷼"),
        Currency("KWD", "د.ك", minorDigits = 3),
        Currency("CNY", "¥"),
        Currency("JPY", "¥", minorDigits = 0),
    )

    fun byCode(code: String): Currency = all.firstOrNull { it.code == code } ?: Currency(code, code)
}

/** A money amount in minor units (paisa/cents). Never use floating point for money. */
data class Money(val amountMinor: Long, val currencyCode: String) {
    operator fun plus(other: Money): Money {
        require(currencyCode == other.currencyCode) { "Currency mismatch: $currencyCode vs ${other.currencyCode}" }
        return Money(Math.addExact(amountMinor, other.amountMinor), currencyCode)
    }

    operator fun minus(other: Money): Money {
        require(currencyCode == other.currencyCode) { "Currency mismatch: $currencyCode vs ${other.currencyCode}" }
        return Money(Math.subtractExact(amountMinor, other.amountMinor), currencyCode)
    }

    operator fun unaryMinus(): Money = Money(Math.negateExact(amountMinor), currencyCode)
}
