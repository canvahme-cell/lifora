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
    /** Which ways it was seen: each tells of one transaction once, so another way telling of it is no second one. */
    val sources: Set<MoneySource> = emptySet(),
    /** Fingerprints of the texts it was read from ([MoneyText.key]). */
    val texts: Set<String> = emptySet(),
    /** Who was paid, by name. */
    val payee: String = "",
) {
    /** A recharge or a pack for a phone, or a payment to a phone company. */
    val forPhone: Boolean get() = !incoming && (kind == MoneyMessages.RECHARGE || kind == MoneyMessages.PACK || payee.isNotBlank() && MoneyMessages.operator(payee) != null)
}

/** Where money was read. */
enum class MoneySource { SMS, NOTIFICATION, SCREEN }

object MoneyText {
    private val ONCE = Regex("balance|\\bbal\\b|bal[.:]|ব্যালেন্স|\\d{1,2}:\\d{2}", RegexOption.IGNORE_CASE)

    /** A fingerprint of a message; it starts with "!" when a second transaction could not read the same (it has a balance or a time). */
    fun key(text: String): String {
        val plain = text.lowercase().filter { it.isLetterOrDigit() }
        if (plain.isEmpty()) return ""
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(plain.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        return (if (ONCE.containsMatchIn(text)) "!" else "") + hash
    }
}

/**
 * Decides whether a freshly parsed money message is a transaction already captured (so the sources become one entry), a
 * clearly different one, or an uncertain near-match. The rule, in order:
 *
 * 1. A shared transaction id (TrxID) → the same transaction, for certain. Two different ids of a wallet → two transactions.
 * 2. The very same text again → the same; if nothing in it is unique (no balance, no time) only at once, later uncertain.
 * 3. Otherwise, among captures with the same provider, amount and direction inside the time window:
 *    - the counterparty (phone / account digits, or name) matches → the same transaction;
 *    - exactly one side names a counterparty → treat as the same (the other source just did not print it), enrich;
 *    - both name a counterparty and they differ → genuinely different transactions, keep both;
 *    - neither names one → the same when it came another way (SMS and app each tell of it once), else uncertain.
 *    A recharge or pack told of by the phone company and the payment in the wallet are one purchase.
 * 4. The same from another way, hours later (a late SMS) → uncertain.
 *
 * Losing a real transaction (a wrong merge) is worse than a rare duplicate, so an uncertain match never drops anything.
 */
object MoneyReconcile {
    const val WINDOW_MS = 15 * 60 * 1000L
    /** The same words again so soon are the same message shown again. */
    private const val AT_ONCE_MS = 2 * 60 * 1000L
    /** An SMS may come this late. */
    private const val LATE_MS = 6 * 60 * 60 * 1000L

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

    /** A wallet gives every transaction one id. A bank's app and its SMS may each have a number of their own. */
    private fun twoIds(a: MoneyCaptureRecord, b: MoneyCaptureRecord) =
        a.provider != AccountType.BANK && a.reference.isNotBlank() && b.reference.isNotBlank() && !a.reference.equals(b.reference, ignoreCase = true)

    private fun otherWay(a: MoneyCaptureRecord, b: MoneyCaptureRecord) = a.sources.isNotEmpty() && b.sources.isNotEmpty() && a.sources.none { it in b.sources }

    private fun otherParty(a: MoneyCaptureRecord, b: MoneyCaptureRecord) = a.counterparty.isNotBlank() && b.counterparty.isNotBlank() && !sameParty(a.counterparty, b.counterparty)

    /** One is the phone company's word of a purchase, the other the wallet's or the bank's word of paying it. */
    private fun twoTellers(a: MoneyCaptureRecord, b: MoneyCaptureRecord): Boolean {
        if (a.incoming || b.incoming || (a.provider == AccountType.OTHER) == (b.provider == AccountType.OTHER)) return false
        val payer = if (a.provider == AccountType.OTHER) b else a
        return payer.transferTo == null && payer.kind != "send money" && payer.kind != "cash out" && !otherParty(a, b)
    }

    fun decide(recent: List<MoneyCaptureRecord>, incoming: MoneyCaptureRecord, windowMs: Long = WINDOW_MS): Decision {
        if (incoming.reference.isNotBlank()) {
            recent.firstOrNull { it.reference.isNotBlank() && it.reference.equals(incoming.reference, ignoreCase = true) }
                ?.let { return Decision.Duplicate(it) }
        }
        val alike = recent.filter { it.amountMinor == incoming.amountMinor && it.incoming == incoming.incoming && (it.provider == incoming.provider && !twoIds(it, incoming) || twoTellers(it, incoming)) }
        val again = alike.filter { r -> r.texts.any { it.isNotEmpty() && it in incoming.texts } }
        again.firstOrNull { r -> abs(incoming.at - r.at) <= AT_ONCE_MS || r.texts.any { it.startsWith("!") && it in incoming.texts } }?.let { return Decision.Duplicate(it) }
        val near = alike.filter { abs(incoming.at - it.at) <= windowMs }
        val late = again.firstOrNull() ?: alike.firstOrNull { abs(incoming.at - it.at) in (windowMs + 1)..LATE_MS && otherWay(it, incoming) && !otherParty(it, incoming) }
        if (near.isEmpty()) return late?.let { Decision.Possible(it) } ?: transferOrCreate(recent, incoming, windowMs)

        near.filter { twoTellers(it, incoming) }.minByOrNull { abs(incoming.at - it.at) }?.let { return Decision.Duplicate(it) }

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
        near.firstOrNull { it.counterparty.isBlank() && otherWay(it, incoming) }?.let { return Decision.Duplicate(it) }
        (bothMissing ?: late)?.let { return Decision.Possible(it) }
        return transferOrCreate(recent, incoming, windowMs) // every near match named a different party
    }

    /** With no same-direction duplicate, check for the opposite leg of a self-transfer; otherwise it is a new entry. */
    private fun transferOrCreate(recent: List<MoneyCaptureRecord>, incoming: MoneyCaptureRecord, windowMs: Long): Decision {
        if (incoming.provider != AccountType.OTHER && !incoming.forPhone) recent.firstOrNull {
            it.provider != AccountType.OTHER && !it.forPhone && it.amountMinor == incoming.amountMinor &&
                it.incoming != incoming.incoming &&
                it.provider != incoming.provider &&
                abs(incoming.at - it.at) <= windowMs
        }?.let { return Decision.PossibleTransfer(it) }
        return Decision.Create
    }
}
