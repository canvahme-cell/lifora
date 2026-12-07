package com.lifora.core.model.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class FinanceMathTest {
    private val cash = Account("cash", "Cash", null, AccountType.CASH, "BDT", 1_000_00)
    private val bkash = Account("bkash", "bKash", null, AccountType.BKASH, "BDT", 0)

    private fun t(type: TxnType, amount: Long, acc: String = "cash", to: String? = null, bu: String? = "personal", toBu: String? = null, cat: String? = null) =
        Transaction(id = "$type$amount$acc", type = type, amountMinor = amount, currency = "BDT", occurredAt = 0,
            accountId = acc, toAccountId = to, businessUnitId = bu, toBusinessUnitId = toBu, categoryId = cat)

    @Test
    fun `account balance applies every kind of movement`() {
        val txns = listOf(
            t(TxnType.EXPENSE, 850_00),                 // groceries
            t(TxnType.INCOME, 2_000_00),                // sale
            t(TxnType.TRANSFER, 300_00, to = "bkash"),  // cash → bKash
            t(TxnType.LOAN_GIVEN, 500_00),              // lent Rahim
            t(TxnType.REPAYMENT_RECEIVED, 200_00),      // Rahim paid back part
            t(TxnType.LOAN_TAKEN, 1_000_00),
            t(TxnType.REPAYMENT_PAID, 400_00),
        )
        // 1000 - 850 + 2000 - 300 - 500 + 200 + 1000 - 400 = 2150
        assertEquals(2_150_00, FinanceMath.balance(cash, txns))
        assertEquals(300_00, FinanceMath.balance(bkash, txns))
    }

    @Test
    fun `business transfer within one account leaves the balance unchanged`() {
        val draw = t(TxnType.BUSINESS_TRANSFER, 5_000_00, to = "cash", bu = "fish", toBu = "personal")
        assertEquals(cash.openingBalanceMinor, FinanceMath.balance(cash, listOf(draw)))
    }

    @Test
    fun `transfer between currencies uses the received amount`() {
        val usd = Account("usd", "Payoneer", null, AccountType.OTHER, "USD", 0)
        val tx = Transaction("x", TxnType.TRANSFER, 100_00, "USD", 0, "usd", toAccountId = "bkash", toAmountMinor = 12_250_00)
        assertEquals(-100_00, FinanceMath.balance(usd, listOf(tx)))
        assertEquals(12_250_00, FinanceMath.balance(bkash, listOf(tx)))
    }

    @Test
    fun `ledger remaining with partial payments`() {
        val due = Due("d", "rahim", "fish", DueDirection.RECEIVABLE, 5_000_00, "BDT", 0, dueAt = 100)
        val pays = listOf(DuePayment("p1", "d", 2_000_00, 10, "cash", null), DuePayment("p2", "d", 1_500_00, 20, "cash", null))
        assertEquals(1_500_00, FinanceMath.remaining(due, pays))
        assertEquals(0.7f, FinanceMath.progress(due, pays), 0.0001f)
        assertFalse(FinanceMath.isSettled(due, pays))
        assertTrue(FinanceMath.isOverdue(due, pays, now = 101))
        assertFalse(FinanceMath.isOverdue(due, pays, now = 99))

        val all = pays + DuePayment("p3", "d", 2_000_00, 30, "cash", null)
        assertEquals(0, FinanceMath.remaining(due, all))
        assertEquals(500_00, FinanceMath.overpaid(due, all))
        assertTrue(FinanceMath.isSettled(due, all))
        assertFalse(FinanceMath.isOverdue(due, all, now = 1_000))
    }

    @Test
    fun `net worth`() {
        assertEquals(10_000_00 + 4_500_00 - 1_200_00, FinanceMath.netWorth(10_000_00, 4_500_00, 1_200_00))
        assertEquals(-500_00, FinanceMath.netWorth(0, 0, 500_00))
        assertEquals(1_500_00, FinanceMath.netWorth(500_00, 0, 0, assets = 1_000_00))
    }

    @Test
    fun `currency conversion to base`() {
        val rates = mapOf("USD" to FxRate("USD", 122_500_000, 0), "KWD" to FxRate("KWD", 398_000_000, 0))
        assertEquals(12_250_00L, FinanceMath.toBase(100_00, "USD", "BDT", rates))
        assertEquals(1_23L, FinanceMath.toBase(1, "USD", "BDT", rates)) // 0.01 USD = 1.225 BDT → 1.23
        assertEquals(398_00L, FinanceMath.toBase(1_000, "KWD", "BDT", rates)) // 1.000 KWD (3 decimals)
        assertEquals(777L, FinanceMath.toBase(777, "BDT", "BDT", rates))
        assertNull(FinanceMath.toBase(100, "EUR", "BDT", rates))
    }

    @Test
    fun `reports per business and category`() {
        val txns = listOf(
            t(TxnType.INCOME, 10_000_00, bu = "fish", cat = "sales"),
            t(TxnType.EXPENSE, 150_00, bu = "fish", cat = "cng"),
            t(TxnType.EXPENSE, 3_000_00, bu = "fish", cat = "stock"),
            t(TxnType.EXPENSE, 850_00, bu = "personal", cat = "groceries"),
            t(TxnType.EXPENSE, 420_00, bu = "personal", cat = "medicine"),
            t(TxnType.LOAN_GIVEN, 5_000_00, bu = "fish"),
            t(TxnType.BUSINESS_TRANSFER, 2_000_00, bu = "fish", toBu = "personal", to = "cash"),
        )
        val fish = Reports.summary(txns, "fish")
        assertEquals(10_000_00, fish.incomeMinor)
        assertEquals(3_150_00, fish.expenseMinor)
        assertEquals(6_850_00, fish.profitMinor)
        assertEquals(2_000_00, fish.transferOutMinor)
        assertEquals(2_000_00, Reports.summary(txns, "personal").transferInMinor)

        val all = Reports.summary(txns)
        assertEquals(10_000_00, all.incomeMinor)
        assertEquals(4_420_00, all.expenseMinor) // loans and transfers are not expenses

        val parents = mapOf("cng" to "transport", "groceries" to "food", "medicine" to "health", "stock" to "business")
        val cats = Reports.byCategory(txns, TxnType.EXPENSE, parentOf = { parents[it] })
        assertEquals("business", cats.first().categoryId)
        assertEquals(4, cats.size)

        val biz = Reports.byBusiness(txns)
        assertEquals("fish", biz.first().businessUnitId)
        assertEquals(6_850_00, biz.first().profitMinor)
        assertEquals(-1_270_00, biz.first { it.businessUnitId == "personal" }.profitMinor)
    }

    @Test
    fun `unit price for fair comparison`() {
        // Spa water 500 ml for ৳20 → ৳40 per litre
        assertEquals(40_00, UnitPrice.perBaseUnit(20_00, BigDecimal("500"), UnitPrice.Unit.ML))
        // 1.5 L for ৳35 → ৳23.33 per litre
        assertEquals(23_33, UnitPrice.perBaseUnit(35_00, BigDecimal("1.5"), UnitPrice.Unit.L))
        // 250 g for ৳90 → ৳360 per kg
        assertEquals(360_00, UnitPrice.perBaseUnit(90_00, BigDecimal("250"), UnitPrice.Unit.G))
        // 1 dozen eggs for ৳150 → ৳12.50 per piece
        assertEquals(12_50, UnitPrice.perBaseUnit(150_00, BigDecimal("1"), UnitPrice.Unit.DOZEN))
    }

    @Test
    fun oneAccountManyBusinesses() {
        val bkash = Account("bk", "bKash", null, AccountType.BKASH, "BDT", 1_000, defaultBusinessUnitId = null)
        val t = listOf(
            Transaction("1", TxnType.INCOME, 30_000, "BDT", 1, "bk", businessUnitId = "fish"),
            Transaction("2", TxnType.INCOME, 15_000, "BDT", 2, "bk", businessUnitId = "shop"),
            Transaction("3", TxnType.EXPENSE, 5_000, "BDT", 3, "bk", businessUnitId = "fish"),
            // Fish money moved to personal inside the same bKash: balance unchanged, shares move.
            Transaction("4", TxnType.BUSINESS_TRANSFER, 2_000, "BDT", 4, "bk", toAccountId = "bk", businessUnitId = "fish", toBusinessUnitId = "personal"),
        )
        val shares = FinanceMath.businessShares(bkash, t)
        assertEquals(1_000L, shares[null])
        assertEquals(23_000L, shares["fish"])
        assertEquals(15_000L, shares["shop"])
        assertEquals(2_000L, shares["personal"])
        assertEquals(FinanceMath.balance(bkash, t), shares.values.sum())
        assertEquals("fish", FinanceMath.businessesUsing("bk", t).first())
    }
}
