package com.lifora.core.ai

import com.lifora.core.database.entity.AiUsageEntity

/** What one request to the AI is for, within one message of the user. */
enum class AiStep {
    /** It only says what sorts of things the message holds. */
    SORT,
    /** It works out what they mean: it either answers at once, or says what it needs. */
    UNDERSTAND,
    /** It goes on with the rules it asked for. */
    RULES,
    /** It answers from what the phone found. */
    ANSWER,
    /** Something was missing or wrong, and it is told so. */
    CHECK,
}

/** What a request is made up of, for the usage page. */
enum class AiShare {
    /** How to work and answer; the same for everybody. */
    RULES,
    /** Their accounts, categories, people, projects, skills and settings. */
    LISTS,
    /** What is remembered about them, their corrections and how they filed things before. */
    MEMORY,
    /** The time, and how today and yesterday stand. */
    NOW,
    /** Their words, and the talk before them. */
    SAID,
    /** What the phone looked up for this. */
    FOUND;

    companion object {
        internal const val APP_NOW = "In the app now:\n"
        internal const val THEY_SAY = "\n\nThey say:\n"

        /** How heavy each part of a request is, compared with the others. Only sizes: none of the text is kept. */
        internal fun weigh(system: Map<AiShare, String>, prompt: String): Map<AiShare, Int> {
            val glance = if (prompt.startsWith(APP_NOW)) prompt.substringBefore(THEY_SAY, "") else ""
            val rest = prompt.substring(glance.length)
            val said = rest.substringBefore("\n\n---\n")
            return (system.mapValues { weight(it.value) } + mapOf(NOW to weight(system[NOW].orEmpty()) + weight(glance), SAID to weight(said), FOUND to weight(rest.substring(said.length)))).filterValues { it > 0 }
        }

        /** A Bangla letter takes about two and a half times as many tokens as a Latin one. */
        private fun weight(s: String) = s.length * 2 + s.count { it in '\u0980'..'\u09FF' } * 3

        /** [tokens] divided by weight, as it is written in the usage history: "RULES:2650,LISTS:400". */
        internal fun write(shares: Map<AiShare, Int>, tokens: Long): String {
            val all = shares.values.sumOf { it.toLong() }
            return if (all == 0L || tokens <= 0) "" else shares.entries.sortedBy { it.key }.joinToString(",") { (k, w) -> "${k.name}:${tokens * w / all}" }
        }

        fun read(s: String): List<Pair<AiShare, Long>> = s.split(',').mapNotNull { p ->
            val k = entries.firstOrNull { it.name == p.substringBefore(':') } ?: return@mapNotNull null
            p.substringAfter(':', "").toLongOrNull()?.takeIf { it > 0 }?.let { k to it }
        }
    }
}

/** The message a request belongs to, for the usage page: an id made up for it (never the words), and what it is for. */
data class AiPart(val turn: String, val usedFor: AiTask, val step: AiStep, /** See [AiShare.weigh]. */ val shares: Map<AiShare, Int> = emptyMap())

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
