package com.lifora.core.ai

import com.lifora.core.database.entity.AiUsageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AiUsageTurnsTest {
    private fun call(id: String, at: Long, sent: Long, got: Long, turn: String = "", kept: Long = 0, task: String = "INBOX", usedFor: String = "", ok: Boolean = true) =
        AiUsageEntity(id, at, task, "c", "C", "m", sent, got, 3, 10, ok, tokensKept = kept, turn = turn, usedFor = usedFor)

    @Test
    fun allThatOneMessageTookStandsTogether() {
        val rows = listOf(
            call("4", 40, 50, 5), call("3", 30, 3100, 400, "t1", 1000, "ASSISTANT"), call("x", 25, 70, 7, "t2", ok = false), call("2", 20, 5400, 300, "t1", 2000, usedFor = "ASSISTANT"), call("1", 10, 60, 6),
        )
        val turns = UsageTurn.of(rows)
        assertEquals("the newest first", listOf(listOf("4"), listOf("2", "3"), listOf("x"), listOf("1")), turns.map { t -> t.calls.map { it.id } })
        val talk = turns[1]
        assertEquals(listOf<Any>("ASSISTANT", 8500L, 700L, 3000L, 6L, 20L, 30L), listOf(talk.job, talk.tokensIn, talk.tokensOut, talk.tokensKept, talk.usdMicro, talk.durationMs, talk.at))
        assertEquals("one that belongs to no message", "INBOX", turns[0].job)
        assertFalse(turns[2].ok)
    }

    @Test
    fun whatWasSentIsDividedWithoutKeepingAnyOfIt() {
        val system = mapOf(AiShare.RULES to "r".repeat(600), AiShare.LISTS to "l".repeat(100), AiShare.MEMORY to "", AiShare.NOW to "n".repeat(50))
        val w = AiShare.weigh(system, AiShare.APP_NOW + "g".repeat(50 - AiShare.APP_NOW.length) + AiShare.THEY_SAY + "s".repeat(100 - AiShare.THEY_SAY.length) + "\n\n---\n" + "f".repeat(94))
        val written = AiShare.write(w, 1000)
        assertEquals("RULES:600,LISTS:100,NOW:100,SAID:100,FOUND:100", written)
        assertEquals(listOf(AiShare.RULES to 600L, AiShare.LISTS to 100L, AiShare.NOW to 100L, AiShare.SAID to 100L, AiShare.FOUND to 100L), AiShare.read(written))
        assertEquals("an earlier row has none", emptyList<Any>(), AiShare.read(""))
    }

    @Test
    fun onlyModelsThatAllowItAnswerWithoutThinking() {
        assertEquals(listOf(true, false, false), listOf("claude-haiku-5-5", "claude-opus-5-6", "claude-sonnet-5-5").map { ClaudeProvider.canSkipThinking(it) })
    }
}
