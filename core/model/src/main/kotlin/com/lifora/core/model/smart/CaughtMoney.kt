package com.lifora.core.model.smart

import com.lifora.core.model.finance.Account
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.finance.Transaction
import com.lifora.core.model.finance.TxnType

/**
 * What the pop-up shows for money read from a message or a screen: an expense, an income or a move between the user's
 * own accounts, with each side filled in only when it is certain or was so the last time. Whatever stays empty is asked.
 */
class CaughtMoney(accounts: List<Account>, private val place: MoneyPlace, private val past: List<Transaction>) {
    private val accounts = accounts.filter { !it.archived }

    /** The one account of this sort; null with none or several ("the bank", with two banks). */
    private fun only(type: AccountType?) = type?.let { t -> accounts.filter { it.type == t }.singleOrNull()?.id }

    /**
     * The sort it seems to be. What came in is income, also a "Cash In": someone may have paid it in at an agent. It is
     * the user's own money only when both sides were seen, when cash was taken out, or when they added it themselves.
     */
    fun kindOf(r: MoneyCaptureRecord): SmartKind = when {
        r.transferTo != null || r.kind == "cash out" || r.kind == "add money" && r.counterparty.isBlank() -> SmartKind.TRANSFER
        r.incoming -> SmartKind.INCOME
        else -> SmartKind.EXPENSE
    }

    fun asKind(base: SmartProposal, r: MoneyCaptureRecord, kind: SmartKind): SmartProposal {
        // The phone company does not know what it was paid with.
        val mine = only(r.provider.takeIf { it != AccountType.OTHER })
        val p = base.copy(
            kind = kind, title = title(r), accountType = null, incoming = kind == SmartKind.INCOME, accountId = null, accountFrom = null, toAccountId = null,
            categoryId = base.categoryId.takeIf { base.kind == kind }, unsure = emptyList(),
        )
        if (kind == SmartKind.TRANSFER) {
            // The other side: the wallet the message named, cash for cash, else where it went the last time.
            val moves = past.filter { it.type == TxnType.TRANSFER }.sortedByDescending { it.occurredAt }
            val cash = if (r.kind == "cash out" || r.kind == "cash in") only(AccountType.CASH) else null
            val other = only(r.transferTo) ?: if (r.transferTo != null || mine == null) null else cash
                ?: (if (r.incoming) moves.firstOrNull { it.toAccountId == mine }?.accountId else moves.firstOrNull { it.accountId == mine }?.toAccountId)
                    ?.takeIf { id -> id != mine && accounts.any { it.id == id } }
            return if (r.incoming) p.copy(accountId = other, toAccountId = mine) else p.copy(accountId = mine, toAccountId = other)
        }
        if (mine != null) return place.fill(p.copy(accountId = mine, accountFrom = PlaceFrom.SAID))
        // Not certain which account: the user says it, it never quietly becomes another one.
        return place.fill(p).copy(accountId = null, accountFrom = null)
    }

    /** Whether it can be saved as it stands. */
    fun ready(p: SmartProposal): Boolean {
        if (p.accountId == null || (p.amountMinor ?: 0) <= 0) return false
        return p.kind != SmartKind.TRANSFER || (p.toAccountId != null && p.toAccountId != p.accountId && !twoCurrencies(p))
    }

    /** Two currencies need two amounts, which only the editor asks for. */
    fun twoCurrencies(p: SmartProposal): Boolean {
        fun currency(id: String?) = accounts.firstOrNull { it.id == id }?.currency
        return p.kind == SmartKind.TRANSFER && p.accountId != null && p.toAccountId != null && currency(p.accountId) != currency(p.toAccountId)
    }

    /** The categories of this kind used most lately, the first being the most used. */
    fun usualCategories(kind: SmartKind): List<String> {
        val type = if (kind == SmartKind.INCOME) TxnType.INCOME else TxnType.EXPENSE
        return past.filter { it.type == type }.sortedByDescending { it.occurredAt }.take(120).mapNotNull { it.categoryId }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }

    companion object {
        /** What is kept as the description; the amount has its own place. */
        fun title(r: MoneyCaptureRecord): String =
            listOf(r.kind.replaceFirstChar { it.uppercase() }, r.payee, r.counterparty, r.reference.ifBlank { null }?.let { "TrxID $it" }.orEmpty())
                .filter { it.isNotBlank() }.joinToString(" • ").ifBlank { r.provider.name.lowercase().replaceFirstChar { it.uppercase() } }
    }
}
