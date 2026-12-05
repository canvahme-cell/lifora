package com.lifora.core.model.finance

/** What a person owns and owes on their zakat date. Money in minor units (paisa); metals in grams. */
data class ZakatInput(
    val cashMinor: Long = 0,
    val receivablesMinor: Long = 0,
    val goldGrams: Double = 0.0,
    val goldPricePerGramMinor: Long = 0,
    val silverGrams: Double = 0.0,
    val silverPricePerGramMinor: Long = 0,
    val businessGoodsMinor: Long = 0,
    val investmentsMinor: Long = 0,
    val otherMinor: Long = 0,
    val debtsDueMinor: Long = 0,
    /** Silver nisab (lower, used by many scholars in Bangladesh) or gold nisab. */
    val silverNisab: Boolean = true,
)

data class ZakatResult(val totalAssetsMinor: Long, val netMinor: Long, val nisabMinor: Long, val dueMinor: Long) {
    val payable: Boolean get() = dueMinor > 0
}

object Zakat {
    const val GOLD_NISAB_GRAMS = 87.48 // 7.5 tola
    const val SILVER_NISAB_GRAMS = 612.36 // 52.5 tola
    const val GRAMS_PER_TOLA = 11.664

    fun calculate(i: ZakatInput): ZakatResult {
        val gold = (i.goldGrams * i.goldPricePerGramMinor).toLong()
        val silver = (i.silverGrams * i.silverPricePerGramMinor).toLong()
        val total = i.cashMinor + i.receivablesMinor + gold + silver + i.businessGoodsMinor + i.investmentsMinor + i.otherMinor
        val net = (total - i.debtsDueMinor).coerceAtLeast(0)
        val nisab = if (i.silverNisab) (SILVER_NISAB_GRAMS * i.silverPricePerGramMinor).toLong() else (GOLD_NISAB_GRAMS * i.goldPricePerGramMinor).toLong()
        val due = if (nisab > 0 && net >= nisab) Math.round(net * 0.025) else 0L
        return ZakatResult(total, net, nisab, due)
    }
}
