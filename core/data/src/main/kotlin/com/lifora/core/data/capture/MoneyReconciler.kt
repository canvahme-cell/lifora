package com.lifora.core.data.capture

import android.content.Context
import com.lifora.core.data.inbox.InboxRepository
import com.lifora.core.model.finance.AccountType
import com.lifora.core.model.finance.MoneyCaptureRecord
import com.lifora.core.model.finance.MoneyMessage
import com.lifora.core.model.finance.MoneyReconcile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The single place money read from an SMS or a bKash / Nagad success screen turns into an Inbox entry. It holds the
 * recent captures so the two sources reconcile into one entry: a repeat of the same transaction is skipped (and the
 * kept entry enriched with whatever the other source knew), a clearly different transaction is added, and an uncertain
 * near-match is added but flagged. See [MoneyReconcile] for the rule.
 */
@Singleton
class MoneyReconciler @Inject constructor(
    private val inbox: InboxRepository,
    private val clock: Clock,
    @ApplicationContext private val appContext: Context,
) {
    /** What [ingest] did, so the caller knows whether to post a notification (only for a newly added entry). */
    data class Result(val inboxId: String?, val merged: Boolean, val flagged: Boolean)

    suspend fun ingest(m: MoneyMessage, rawText: String): Result {
        val now = clock.millis()
        val recent = load().filter { now - it.at <= KEEP_MS }
        val incoming = MoneyCaptureRecord(
            inboxId = "", at = now, provider = m.provider, amountMinor = m.amountMinor,
            incoming = m.incoming, counterparty = m.counterparty, reference = m.reference,
            feeMinor = m.feeMinor, kind = m.kind,
        )
        return when (val d = MoneyReconcile.decide(recent, incoming)) {
            is MoneyReconcile.Decision.Duplicate -> {
                enrich(d.of, m)
                save(recent.map { if (it.inboxId == d.of.inboxId) it.enrichedWith(m) else it })
                Result(d.of.inboxId, merged = true, flagged = false)
            }
            is MoneyReconcile.Decision.Possible -> {
                val id = inbox.capture(MoneyCapture.header(m) + "\n" + POSSIBLE_DUP_NOTE + "\n" + rawText.take(400))
                    ?: return Result(null, merged = false, flagged = false)
                save(recent + incoming.copy(inboxId = id))
                Result(id, merged = false, flagged = true)
            }
            is MoneyReconcile.Decision.PossibleTransfer -> {
                val id = inbox.capture(MoneyCapture.header(m) + "\n" + POSSIBLE_TRANSFER_NOTE + "\n" + rawText.take(400))
                    ?: return Result(null, merged = false, flagged = false)
                save(recent + incoming.copy(inboxId = id))
                Result(id, merged = false, flagged = true)
            }
            MoneyReconcile.Decision.Create -> {
                val id = inbox.capture(MoneyCapture.header(m) + "\n" + rawText.take(400))
                    ?: return Result(null, merged = false, flagged = false)
                save(recent + incoming.copy(inboxId = id))
                Result(id, merged = false, flagged = false)
            }
        }
    }

    /** Fills the kept Inbox item's header with anything the second source added (transaction id, fee, counterparty). */
    private suspend fun enrich(of: MoneyCaptureRecord, m: MoneyMessage) {
        val existing = runCatching { inbox.items.first() }.getOrNull()?.firstOrNull { it.id == of.inboxId } ?: return
        val merged = MoneyMessage(
            provider = of.provider,
            incoming = of.incoming,
            amountMinor = of.amountMinor,
            feeMinor = if (of.feeMinor > 0) of.feeMinor else m.feeMinor,
            counterparty = of.counterparty.ifBlank { m.counterparty },
            reference = of.reference.ifBlank { m.reference },
            kind = of.kind.ifBlank { m.kind },
        )
        val lines = existing.text.lines()
        val body = if (lines.size > 1) "\n" + lines.drop(1).joinToString("\n") else ""
        inbox.updateText(of.inboxId, MoneyCapture.header(merged) + body)
    }

    private fun MoneyCaptureRecord.enrichedWith(m: MoneyMessage) = copy(
        counterparty = counterparty.ifBlank { m.counterparty },
        reference = reference.ifBlank { m.reference },
        feeMinor = if (feeMinor > 0) feeMinor else m.feeMinor,
        kind = kind.ifBlank { m.kind },
    )

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(): List<MoneyCaptureRecord> =
        prefs().getStringSet(KEY, emptySet()).orEmpty().mapNotNull(::decode)

    private fun save(records: List<MoneyCaptureRecord>) {
        val kept = records.sortedBy { it.at }.takeLast(MAX).map(::encode).toSet()
        prefs().edit().putStringSet(KEY, kept).apply()
    }

    private fun encode(r: MoneyCaptureRecord) = listOf(
        r.inboxId, r.at.toString(), r.provider.name, r.amountMinor.toString(), r.incoming.toString(),
        r.counterparty.clean(), r.reference.clean(), r.feeMinor.toString(), r.kind.clean(),
    ).joinToString(SEP)

    private fun decode(s: String): MoneyCaptureRecord? {
        val p = s.split(SEP)
        if (p.size < 9) return null
        return runCatching {
            MoneyCaptureRecord(
                inboxId = p[0], at = p[1].toLong(), provider = AccountType.valueOf(p[2]),
                amountMinor = p[3].toLong(), incoming = p[4].toBoolean(), counterparty = p[5],
                reference = p[6], feeMinor = p[7].toLong(), kind = p[8],
            )
        }.getOrNull()
    }

    private fun String.clean() = replace(SEP, " ").replace("\n", " ")

    private companion object {
        const val PREFS = "money_capture"
        const val KEY = "recent"
        const val SEP = "\u001f"
        const val MAX = 80
        const val KEEP_MS = 24L * 60 * 60 * 1000
        const val POSSIBLE_DUP_NOTE = "⚠️ সম্ভাব্য ডুপ্লিকেট / possible duplicate"
        const val POSSIBLE_TRANSFER_NOTE = "🔁 সম্ভাব্য নিজের অ্যাকাউন্টে ট্রান্সফার / possible transfer between your accounts"
    }
}
