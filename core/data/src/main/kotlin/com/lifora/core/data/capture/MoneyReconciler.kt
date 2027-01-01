package com.lifora.core.data.capture

import android.content.Context
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyMessages
import com.lifora.core.model.finance.MoneyReconcile
import com.lifora.core.model.finance.MoneySource
import com.lifora.core.model.finance.MoneyText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single place money read from an SMS, a bank / mobile-money app notification, or a success screen turns into an
 * Inbox entry. It holds the recent captures so the sources reconcile into one entry: a repeat of the same transaction
 * is skipped (and the kept entry enriched), a clearly different one is added, an uncertain near-match is flagged, and
 * the two legs of a transfer between the user's own accounts are merged into one Move Money entry. The note it writes
 * is a short clean line; the structured fields are kept here (keyed by Inbox id) so the Inbox need not re-parse the
 * text — [lookup]. See [MoneyReconcile] for the matching rule.
 */
@Singleton
class MoneyReconciler @Inject constructor(
    private val inbox: InboxRepository,
    private val txns: com.lifora.core.data.finance.TransactionRepository,
    private val clock: Clock,
    @ApplicationContext private val appContext: Context,
) {
    /**
     * What [ingest] did, so the caller knows whether to show it: only a newly added entry, and one that is [flagged] as
     * perhaps the same as another only quietly.
     */
    data class Result(val inboxId: String?, val merged: Boolean, val flagged: Boolean)

    /** One after the other: an SMS and the app's notification often come at the same moment. */
    private val one = kotlinx.coroutines.sync.Mutex()

    suspend fun ingest(m: MoneyMessage, rawText: String, source: MoneySource? = null): Result = one.withLock { take(m, rawText, source) }

    private suspend fun take(m: MoneyMessage, rawText: String, source: MoneySource?): Result {
        val now = clock.millis()
        val recent = load().filter { now - it.at <= KEEP_MS }
        val incoming = MoneyCaptureRecord(
            inboxId = "", at = now, provider = m.provider, amountMinor = m.amountMinor,
            incoming = m.incoming, counterparty = m.counterparty, reference = m.reference,
            feeMinor = m.feeMinor, kind = m.kind, sources = setOfNotNull(source), texts = setOf(MoneyText.key(rawText)).filter { it.isNotEmpty() }.toSet(), payee = m.payee,
        )
        val d = MoneyReconcile.decide(recent, incoming)
        // Its id was here before, however long ago: read, added by hand, filed or thrown away. It never comes a second time.
        if (d !is MoneyReconcile.Decision.Duplicate && m.reference.isNotBlank() && before(m)) return Result(null, merged = true, flagged = false)
        val r = act(d, m, incoming, recent)
        if (r.inboxId != null) remember(m)
        return r
    }

    private suspend fun act(d: MoneyReconcile.Decision, m: MoneyMessage, incoming: MoneyCaptureRecord, recent: List<MoneyCaptureRecord>): Result =
        when (d) {
            is MoneyReconcile.Decision.Duplicate -> {
                // The details first: whoever follows the Inbox line reads them as soon as it changes.
                save(recent.map { if (it.inboxId == d.of.inboxId) it.enrichedWith(m).copy(sources = it.sources + incoming.sources, texts = it.texts + incoming.texts) else it })
                enrich(d.of, m)
                Result(d.of.inboxId, merged = true, flagged = false)
            }
            is MoneyReconcile.Decision.Possible -> {
                val id = inbox.capture(cleanNote(incoming) + "\n" + POSSIBLE_DUP_NOTE)
                    ?: return Result(null, merged = false, flagged = false)
                save(recent + incoming.copy(inboxId = id))
                Result(id, merged = false, flagged = true)
            }
            // The first half may be filed already; then this half is still to be entered.
            is MoneyReconcile.Decision.PossibleTransfer -> if (inbox.items.first().any { it.id == d.of.inboxId }) mergeTransfer(d.of, incoming, recent) else create(incoming, recent)
            MoneyReconcile.Decision.Create -> create(incoming, recent)
        }

    private suspend fun create(incoming: MoneyCaptureRecord, recent: List<MoneyCaptureRecord>): Result {
        val id = inbox.capture(cleanNote(incoming)) ?: return Result(null, merged = false, flagged = false)
        save(recent + incoming.copy(inboxId = id))
        return Result(id, merged = false, flagged = false)
    }

    // ---- transaction ids: kept long after the details are gone ----

    private fun idOf(m: MoneyMessage) = m.reference.uppercase() + SEP + m.amountMinor

    private suspend fun before(m: MoneyMessage): Boolean =
        prefs().getStringSet(IDS, emptySet()).orEmpty().any { it.substringAfter(SEP) == idOf(m) } || txns.hasTrxId(m.reference, m.amountMinor) || inbox.hasTrxId(m.reference)

    private fun remember(m: MoneyMessage) {
        if (m.reference.isBlank()) return
        val have = prefs().getStringSet(IDS, emptySet()).orEmpty()
        if (have.any { it.substringAfter(SEP) == idOf(m) }) return
        val all = have + (clock.millis().toString() + SEP + idOf(m))
        prefs().edit().putStringSet(IDS, if (all.size <= MAX_IDS) all else all.sortedBy { it.substringBefore(SEP).toLongOrNull() ?: 0 }.takeLast(MAX_IDS).toSet()).apply()
    }

    /** The structured capture behind an Inbox item, so the Inbox can propose the right kind without re-parsing text. */
    fun lookup(inboxId: String): MoneyCaptureRecord? = load().firstOrNull { it.inboxId == inboxId }

    /** Merge the two legs of a self-transfer into the already-captured leg's item, as one Move Money entry. */
    private suspend fun mergeTransfer(of: MoneyCaptureRecord, incoming: MoneyCaptureRecord, recent: List<MoneyCaptureRecord>): Result {
        val from = if (!of.incoming) of.provider else incoming.provider
        val to = if (of.incoming) of.provider else incoming.provider
        val ref = of.reference.ifBlank { incoming.reference }
        val merged = of.copy(provider = from, incoming = false, transferTo = to, reference = ref, sources = of.sources + incoming.sources, texts = of.texts + incoming.texts)
        // The details first, as above.
        save(recent.map { if (it.inboxId == of.inboxId) merged else it })
        runCatching { inbox.updateText(of.inboxId, transferNote(from, to, of.amountMinor, ref)) }
        return Result(of.inboxId, merged = true, flagged = true)
    }

    /** Fills the kept Inbox item's note with anything the second source added (transaction id, fee, counterparty). */
    private suspend fun enrich(of: MoneyCaptureRecord, m: MoneyMessage) {
        val existing = runCatching { inbox.items.first() }.getOrNull()?.firstOrNull { it.id == of.inboxId } ?: return
        val merged = of.enrichedWith(m)
        val lines = existing.text.lines()
        val body = if (lines.size > 1) "\n" + lines.drop(1).joinToString("\n") else ""
        runCatching { inbox.updateText(of.inboxId, cleanNote(merged) + body) }
    }

    private fun MoneyCaptureRecord.enrichedWith(m: MoneyMessage) = copy(
        counterparty = counterparty.ifBlank { m.counterparty },
        reference = reference.ifBlank { m.reference },
        feeMinor = if (feeMinor > 0) feeMinor else m.feeMinor,
        // "Recharge" says more than "payment"; and the wallet knows what the phone company did not.
        kind = if (kind.isBlank() || kind == "payment" && m.kind in listOf(MoneyMessages.RECHARGE, MoneyMessages.PACK)) m.kind else kind,
        provider = if (provider == AccountType.OTHER) m.provider else provider,
        payee = payee.ifBlank { m.payee },
    )

    // ---- clean, human notes (short; the structured fields live in the record, not the text) ----

    private fun amount(minor: Long) = "৳" + BigDecimal.valueOf(minor).movePointLeft(2).stripTrailingZeros().toPlainString()

    private fun brand(p: AccountType) = when (p) {
        AccountType.BKASH -> "বিকাশ"
        AccountType.NAGAD -> "নগদ"
        AccountType.ROCKET -> "Rocket"
        AccountType.BANK -> "ব্যাংক"
        AccountType.OTHER -> "SIM"
        else -> "Cash"
    }

    /** A short clean line, e.g. "💳 বিকাশ received ৳500 • 017… • TrxID DKH…". Also parses back if the record is lost. */
    fun cleanNote(r: MoneyCaptureRecord): String {
        val sb = StringBuilder("💳 ").append(brand(r.provider)).append(' ')
        if (r.provider == AccountType.BANK) sb.append("A/C ").append(if (r.incoming) "credited" else "debited")
        else sb.append(r.kind.ifBlank { if (r.incoming) "received" else "sent" })
        sb.append(' ').append(amount(r.amountMinor))
        if (r.payee.isNotBlank()) sb.append(" • ").append(r.payee.clean())
        if (r.counterparty.isNotBlank()) sb.append(" • ").append(r.counterparty.clean())
        if (r.reference.isNotBlank()) sb.append(" • TrxID ").append(r.reference.clean())
        return sb.toString()
    }

    private fun transferNote(from: AccountType, to: AccountType, minor: Long, ref: String): String {
        val sb = StringBuilder("🔁 Move Money ").append(amount(minor)).append(" • ").append(brand(from)).append(" → ").append(brand(to))
        if (ref.isNotBlank()) sb.append(" • TrxID ").append(ref.clean())
        return sb.toString()
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(): List<MoneyCaptureRecord> =
        prefs().getStringSet(KEY, emptySet()).orEmpty().mapNotNull(::decode)

    private fun save(records: List<MoneyCaptureRecord>) {
        val kept = records.sortedBy { it.at }.takeLast(MAX).map(::encode).toSet()
        prefs().edit().putStringSet(KEY, kept).apply()
    }

    private fun encode(r: MoneyCaptureRecord) = listOf(
        r.inboxId, r.at.toString(), r.provider.name, r.amountMinor.toString(), r.incoming.toString(),
        r.counterparty.clean(), r.reference.clean(), r.feeMinor.toString(), r.kind.clean(), r.transferTo?.name.orEmpty(),
        r.sources.joinToString(",") { it.name }, r.texts.joinToString(","), r.payee.clean(),
    ).joinToString(SEP)

    private fun decode(s: String): MoneyCaptureRecord? {
        val p = s.split(SEP)
        if (p.size < 9) return null
        return runCatching {
            MoneyCaptureRecord(
                inboxId = p[0], at = p[1].toLong(), provider = AccountType.valueOf(p[2]),
                amountMinor = p[3].toLong(), incoming = p[4].toBoolean(), counterparty = p[5],
                reference = p[6], feeMinor = p[7].toLong(), kind = p[8],
                transferTo = p.getOrNull(9)?.takeIf { it.isNotBlank() }?.let { runCatching { AccountType.valueOf(it) }.getOrNull() },
                sources = p.getOrNull(10).orEmpty().split(',').mapNotNull { s -> MoneySource.entries.firstOrNull { it.name == s } }.toSet(),
                texts = p.getOrNull(11).orEmpty().split(',').filter { it.isNotEmpty() }.toSet(),
                payee = p.getOrNull(12).orEmpty(),
            )
        }.getOrNull()
    }

    private fun String.clean() = replace(SEP, " ").replace("\n", " ")

    private companion object {
        const val PREFS = "money_capture"
        const val KEY = "recent"
        const val IDS = "ids"
        const val MAX_IDS = 3_000
        const val SEP = "\u001f"
        const val MAX = 80
        const val KEEP_MS = 24L * 60 * 60 * 1000
        const val POSSIBLE_DUP_NOTE = "⚠️ সম্ভাব্য ডুপ্লিকেট / possible duplicate"
    }
}
