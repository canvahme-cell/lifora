package com.lifora.core.model

import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.Deletion
import com.lifora.core.model.finance.Due
import com.lifora.core.model.finance.DueDirection
import com.lifora.core.model.finance.DuePayment
import com.lifora.core.model.finance.FinanceAudit
import com.lifora.core.model.finance.FinanceMath
import com.lifora.core.model.finance.IssueKind
import com.lifora.core.model.finance.Reconcile
import com.lifora.core.model.finance.ReconcileChange
import com.lifora.core.model.finance.ReconcileMode
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.Trashable
import com.lifora.core.model.finance.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceToolsTest {
    private val cash = Account("cash", "Cash", null, AccountType.CASH, "BDT", 1_000_00)
    private val bank = Account("bank", "Bank", null, AccountType.BANK, "BDT", 5_000_00)
    private fun t(id: String, type: TxnType, amount: Long, acc: String = "cash", at: Long = 1_000_000, to: String? = null, refDue: String? = null, due: String? = null, pay: String? = null) =
        Transaction(id, type, amount, "BDT", at, acc, toAccountId = to, refDueId = refDue, dueId = due, duePaymentId = pay)

    @Test fun reconcilePlansEachMode() {
        val balances = mapOf("cash" to 1_200_00L, "bank" to 5_000_00L)
        val plan = Reconcile.plan(
            listOf(cash, bank), balances, real = mapOf("cash" to 1_000_00L, "bank" to 5_500_00L),
            modes = mapOf("bank" to ReconcileMode.OPENING),
        )
        assertEquals(ReconcileChange.Adjust("cash", "BDT", -200_00), plan[0])
        assertEquals(ReconcileChange.Opening("bank", 5_500_00, 500_00), plan[1])
        // Nothing to do when they match.
        assertTrue(Reconcile.plan(listOf(cash), balances, mapOf("cash" to 1_200_00L)).isEmpty())
        assertEquals(mapOf("BDT" to 700_00L), Reconcile.summary(plan, listOf(cash, bank)))
    }

    @Test fun auditFindsEachKind() {
        val txns = listOf(
            Trashable(t("orphan", TxnType.EXPENSE, 10_00, acc = "gone"), false),
            Trashable(t("sale", TxnType.INCOME, 50_00, refDue = "d1"), false),
            Trashable(t("dup1", TxnType.EXPENSE, 20_00, at = 5_000_000), false),
            Trashable(t("dup2", TxnType.EXPENSE, 20_00, at = 5_060_000), false),
            Trashable(t("self", TxnType.TRANSFER, 30_00, to = "cash"), false),
            Trashable(t("repay", TxnType.REPAYMENT_RECEIVED, 5_00, due = "d2", pay = "p-gone"), false),
            Trashable(t("loan", TxnType.LOAN_GIVEN, 100_00, due = "d2"), true),
            Trashable(t("spend", TxnType.EXPENSE, 2_000_00), false),
        )
        val dues = listOf(
            Trashable(Due("d1", "pp", null, DueDirection.RECEIVABLE, 50_00, "BDT", 0, null), true),
            Trashable(Due("d2", "pp", null, DueDirection.RECEIVABLE, 100_00, "BDT", 0, null, originTxnId = "loan"), false),
        )
        val payments = listOf(
            Trashable(DuePayment("p1", "d2", 80_00, 0, "cash", "missing-txn"), false),
            Trashable(DuePayment("p2", "d2", 30_00, 0, "cash", null), false),
        )
        val kinds = FinanceAudit.run(listOf(cash, bank), txns, dues, payments).map { it.kind }.toSet()
        assertEquals(
            setOf(
                IssueKind.MISSING_ACCOUNT, IssueKind.DUE_TRASHED_TXN_ACTIVE, IssueKind.DUPLICATE, IssueKind.SELF_TRANSFER,
                IssueKind.LEDGER_TXN_NO_PAYMENT, IssueKind.TXN_TRASHED_DUE_ACTIVE, IssueKind.OVERPAID, IssueKind.PAYMENT_TXN_MISSING,
                IssueKind.NEGATIVE_CASH,
            ),
            kinds,
        )
        val issues = FinanceAudit.run(listOf(cash, bank), txns, dues, payments)
        assertEquals(listOf("dup1", "dup2"), issues.first { it.kind == IssueKind.DUPLICATE }.txnIds)
        // Only the fixes that lose nothing are "safe".
        assertEquals(setOf(IssueKind.DUE_TRASHED_TXN_ACTIVE, IssueKind.SELF_TRANSFER), issues.filter { it.safe }.map { it.kind }.toSet())
    }

    @Test fun cleanBooksHaveNoIssues() {
        val txns = listOf(Trashable(t("a", TxnType.EXPENSE, 10_00), false), Trashable(t("b", TxnType.INCOME, 10_00, at = 9_000_000), false))
        assertTrue(FinanceAudit.run(listOf(cash, bank), txns, emptyList(), emptyList()).isEmpty())
    }

    @Test fun deletingASaleTakesItsDueAndPayments() {
        val txns = listOf(
            t("sale", TxnType.INCOME, 50_00, refDue = "d1"),
            t("paid", TxnType.REPAYMENT_RECEIVED, 20_00, due = "d1", pay = "p1"),
            t("other", TxnType.EXPENSE, 5_00),
        )
        val plan = Deletion.plan(listOf("sale"), txns, listOf(DuePayment("p1", "d1", 20_00, 0, "cash", "paid")))
        assertEquals(setOf("sale", "paid"), plan.txnIds)
        assertEquals(setOf("d1"), plan.dueIds)
        assertEquals(setOf("p1"), plan.paymentIds)
        assertEquals(3, plan.related(listOf("sale")))
    }

    @Test fun keepBalanceUndoesTheEffect() {
        val removed = listOf(t("e", TxnType.EXPENSE, 30_00), t("tr", TxnType.TRANSFER, 100_00, to = "bank"))
        val fix = Deletion.keepBalance(removed, listOf(cash, bank), 0, "kept")
        val all = listOf(t("x", TxnType.INCOME, 500_00))
        // Balances with the removed rows equal balances with the corrections instead.
        listOf(cash, bank).forEach { a -> assertEquals(FinanceMath.balance(a, all + removed), FinanceMath.balance(a, all + fix)) }
        assertEquals(2, fix.size)
        assertTrue(fix.all { it.type.isAdjustment })
    }

    @Test fun closingTheBooksKeepsTodaysBalance() {
        val txns = listOf(
            t("old1", TxnType.EXPENSE, 30_00, at = 1_000), t("old2", TxnType.TRANSFER, 100_00, to = "bank", at = 2_000),
            t("oldLoan", TxnType.LOAN_GIVEN, 40_00, due = "open", at = 1_500),
            t("new", TxnType.INCOME, 70_00, at = 9_000),
        )
        val plan = Deletion.closeBefore(5_000, txns, openDueIds = setOf("open"), payments = emptyList())
        assertEquals(setOf("old1", "old2"), plan.txnIds)
        assertEquals(listOf("oldLoan"), plan.kept)
        val left = txns.filter { it.id !in plan.txnIds }
        listOf(cash, bank).forEach { a ->
            val moved = a.copy(openingBalanceMinor = a.openingBalanceMinor + (plan.openingDelta[a.id] ?: 0))
            assertEquals(FinanceMath.balance(a, txns), FinanceMath.balance(moved, left))
        }
    }
}
