package com.lifora.core.ai

import com.lifora.core.database.entity.AiUsageEntity

/** What one request to the AI is for, within one message of the user. */
enum class AiStep {
    /** It works out what they mean: it either answers at once, or says what it needs. */
    UNDERSTAND,
    /** It goes on with the rules it asked for. */
    RULES,
    /** It answers from what the phone found. */
    ANSWER,
    /** Something was missing or wrong, and it is told so. */
    CHECK,
}

/** The message a request belongs to, for the usage page: an id made up for it (never the words), and what it is for. */
data class AiPart(val turn: String, val usedFor: AiTask, val step: AiStep)

/** Everything that one message of the user took: its requests, the first one first. */
data class UsageTurn(val calls: List<AiUsageEntity>) {
    val id get() = calls.first().id
    /** When it was done. */
    val at get() = calls.last().at
    val job get() = calls.last().job
    val ok get() = calls.last().ok
    val tokensIn get() = calls.sumOf { it.tokensIn }
    val tokensOut get() = calls.sumOf { it.tokensOut }
    /** Of [tokensIn]: at the low cache price. */
    val tokensKept get() = calls.sumOf { it.tokensKept }
    val usdMicro get() = calls.sumOf { it.usdMicro }
    val durationMs get() = calls.sumOf { it.durationMs }

    companion object {
        /** [rows], newest first, with those of one message together. A request that belongs to none stands alone. */
        fun of(rows: List<AiUsageEntity>): List<UsageTurn> =
            rows.groupBy { it.turn.ifEmpty { "\u0000" + it.id } }.values.map { l -> UsageTurn(l.sortedBy { it.at }) }.sortedByDescending { it.at }
    }
}
