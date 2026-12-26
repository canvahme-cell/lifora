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
}
