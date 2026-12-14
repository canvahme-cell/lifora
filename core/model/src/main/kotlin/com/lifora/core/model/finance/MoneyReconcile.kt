package com.lifora.core.model.finance

import kotlin.math.abs
import kotlin.math.min

/**
 * One money event already captured (from an SMS or a bKash / Nagad success screen), with just enough to tell whether a
 * later capture is the same transaction seen again from the other source.
 */
data class MoneyCaptureRecord(
    val inboxId: String,
    val at: Long,
    val provider: AccountType,
    val amountMinor: Long,
    val incoming: Boolean,
    val counterparty: String = "",
    val reference: String = "",
    val feeMinor: Long = 0,
    val kind: String = "",
    /** When set, this record is a transfer between the user's own accounts: from [provider] to [transferTo]. */
    val transferTo: AccountType? = null,
)

/**
 * Decides whether a freshly parsed money message is a transaction already captured (so the two sources become one
 * entry), a clearly different one, or an uncertain near-match. The rule, in order:
 *
 * 1. A shared transaction id (TrxID) → the same transaction, for certain.
 * 2. Otherwise, among recent captures with the same provider, amount and direction inside the time window:
 *    - the counterparty (phone / account digits, or name) matches → the same transaction;
 *    - exactly one side names a counterparty → treat as the same (the other source just did not print it), enrich;
 *    - both name a counterparty and they differ → genuinely different transactions, keep both;
 *    - neither names a counterparty → uncertain: keep both but flag as a possible duplicate.
 *
 * Losing a real transaction (a wrong merge) is worse than a rare duplicate, so an uncertain match never drops anything.
 */
object MoneyReconcile {
    const val WINDOW_MS = 15 * 60 * 1000L

    sealed interface Decision {
        /** No match: a new entry. */
        data object Create : Decision
        /** The same transaction as [of]: do not add a second entry; enrich the existing one. */
        data class Duplicate(val of: MoneyCaptureRecord) : Decision
        /** An uncertain near-match to [of]: add the entry but flag it so the user can dismiss one. */
        data class Possible(val of: MoneyCaptureRecord) : Decision
        /**
         * Likely the other leg of a transfer between the user's own accounts (same amount, opposite direction, a
         * different provider, within the window) — e.g. a bank debit and the matching wallet credit. Both are kept but
         * flagged, so the user can record one transfer instead of an expense plus an income.
         */
        data class PossibleTransfer(val of: MoneyCaptureRecord) : Decision
    }

    private fun digits(s: String) = s.filter { it.isDigit() }

    /** Whether two counterparties (both present) name the same party: last digits of a phone/account, or an equal name. */
    private fun sameParty(a: String, b: String): Boolean {
        val da = digits(a)
        val db = digits(b)
        if (da.isNotEmpty() && db.isNotEmpty()) {
            val n = min(min(da.length, db.length), 6)
            if (n >= 4) return da.takeLast(n) == db.takeLast(n)
        }
        return a.trim().equals(b.trim(), ignoreCase = true)
    }

    fun decide(recent: List<MoneyCaptureRecord>, incoming: MoneyCaptureRecord, windowMs: Long = WINDOW_MS): Decision {
        if (incoming.reference.isNotBlank()) {
            recent.firstOrNull { it.reference.isNotBlank() && it.reference.equals(incoming.reference, ignoreCase = true) }
                ?.let { return Decision.Duplicate(it) }
        }
        val near = recent.filter {
            it.provider == incoming.provider &&
                it.amountMinor == incoming.amountMinor &&
                it.incoming == incoming.incoming &&
                abs(incoming.at - it.at) <= windowMs
        }
        if (near.isEmpty()) return transferOrCreate(recent, incoming, windowMs)

        var oneMissing: MoneyCaptureRecord? = null
        var bothMissing: MoneyCaptureRecord? = null
        for (r in near) {
            val aBlank = r.counterparty.isBlank()
            val bBlank = incoming.counterparty.isBlank()
            when {
                !aBlank && !bBlank && sameParty(r.counterparty, incoming.counterparty) -> return Decision.Duplicate(r)
                !aBlank && !bBlank -> Unit // both named, different party → a different transaction; keep looking
                aBlank && bBlank -> if (bothMissing == null) bothMissing = r
                else -> if (oneMissing == null) oneMissing = r // exactly one side named the party
            }
        }
        oneMissing?.let { return Decision.Duplicate(it) }
        bothMissing?.let { return Decision.Possible(it) }
        return transferOrCreate(recent, incoming, windowMs) // every near match named a different party
    }

    /** With no same-direction duplicate, check for the opposite leg of a self-transfer; otherwise it is a new entry. */
    private fun transferOrCreate(recent: List<MoneyCaptureRecord>, incoming: MoneyCaptureRecord, windowMs: Long): Decision {
        recent.firstOrNull {
            it.amountMinor == incoming.amountMinor &&
                it.incoming != incoming.incoming &&
                it.provider != incoming.provider &&
                abs(incoming.at - it.at) <= windowMs
        }?.let { return Decision.PossibleTransfer(it) }
        return Decision.Create
    }
}
