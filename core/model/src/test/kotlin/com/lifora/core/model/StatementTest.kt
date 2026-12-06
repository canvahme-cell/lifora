package com.lifora.core.model

import com.lifora.core.model.finance.Statement
import com.lifora.core.model.finance.StatementRow
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StatementTest {
    @Test fun csvDebitCredit() {
        val csv = """
            Bank statement for 1234
            Date,Description,Debit,Credit,Balance
            01/12/2026,"ATM, Dhanmondi",2000.00,,8000.00
            03/12/2026,Salary,,50000.00,58000.00
        """.trimIndent()
        assertEquals(
            listOf(StatementRow(LocalDate.of(2026, 12, 1), "ATM, Dhanmondi", 200000, false), StatementRow(LocalDate.of(2026, 12, 3), "Salary", 5000000, true)),
            Statement.csv(csv),
        )
    }

    @Test fun csvSignedAmount() {
        val rows = Statement.csv("Txn Date;Details;Amount\n2026-12-05;bKash send;-1,250.50\n05-Dec-2026;Refund;300")
        assertEquals(StatementRow(LocalDate.of(2026, 12, 5), "bKash send", 125050, false), rows[0])
        assertEquals(StatementRow(LocalDate.of(2026, 12, 5), "Refund", 30000, true), rows[1])
    }

    @Test fun pdfText() {
        val t = """
            Date Particulars Withdrawal Deposit Balance
            01-12-2026 Opening balance 10,000.00
            02-12-2026 POS Shwapno 1,500.00 8,500.00
            04-12-2026 Transfer from Karim 2,000.00 10,500.00
            05-12-2026 Card fee 100.00 Dr
        """.trimIndent()
        val rows = Statement.text(t)
        assertEquals(3, rows.size)
        assertEquals(StatementRow(LocalDate.of(2026, 12, 2), "POS Shwapno", 150000, false), rows[0])
        assertEquals(true, rows[1].incoming)
        assertEquals(false, rows[2].incoming)
    }

    @Test fun dedupe() {
        val at = LocalDate.of(2026, 12, 2).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val existing = listOf(Transaction("t", TxnType.EXPENSE, 150000, "BDT", at, "acc"))
        val rows = listOf(StatementRow(LocalDate.of(2026, 12, 3), "POS", 150000, false), StatementRow(LocalDate.of(2026, 12, 3), "POS again", 150000, false))
        assertEquals(setOf(0), Statement.duplicates(rows, existing, "acc", ZoneOffset.UTC))
    }
}
