package com.lifora.core.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionsTest {
    @Test
    fun thirdPartyAddressesAreNormalised() {
        assertEquals("https://api.bedrock.com.de", AiEndpoints.claudeBase("https://api.bedrock.com.de/"))
        assertEquals("https://api.bedrock.com.de", AiEndpoints.claudeBase("https://api.bedrock.com.de/v1"))
        assertEquals("https://x.ai/v1/chat/completions", AiEndpoints.openAiChat("https://x.ai", "d"))
        assertEquals("https://x.ai/v1/chat/completions", AiEndpoints.openAiChat("https://x.ai/v1/", "d"))
        assertEquals("https://x.ai/api/v1/chat/completions", AiEndpoints.openAiChat("https://x.ai/api/v1", "d"))
        assertEquals("d", AiEndpoints.openAiChat("", "d"))
        assertEquals("https://api.bedrock.com.de/v1/models?limit=1000", AiEndpoints.modelsUrl(AiConnection("a", "B", AiProvider.CLAUDE, "https://api.bedrock.com.de")))
        assertEquals("https://openrouter.ai/api/v1/models", AiEndpoints.modelsUrl(AiConnection("a", "B", AiProvider.OPENROUTER)))
    }

    @Test
    fun modelListsAreReadAndCheapModelsSuggested() {
        val claude = ModelCatalog.parse(
            AiProvider.CLAUDE,
            """{"data":[{"id":"claude-fable-5-2"},{"id":"claude-fable-5-2[1m]"},{"id":"claude-sonnet-5-5"},{"id":"claude-haiku-5-5"}]}""",
        )
        assertEquals(listOf("claude-fable-5-2", "claude-sonnet-5-5", "claude-haiku-5-5"), claude)
        val c = AiConnection("c", "Bedrock", AiProvider.CLAUDE, models = claude)
        assertEquals("claude-haiku-5-5", ModelCatalog.suggest(c, AiTask.ASSISTANT))
        val or = AiConnection("o", "OR", AiProvider.OPENROUTER, models = listOf("openai/gpt-5", "nvidia/nemotron-3.5-super-vl:free", "nvidia/nemotron-3-ultra-550b-a55b:free"))
        assertEquals("nvidia/nemotron-3-ultra-550b-a55b:free", ModelCatalog.suggest(or, AiTask.INBOX))
        assertEquals("nvidia/nemotron-3.5-super-vl:free", ModelCatalog.suggest(or, AiTask.VISION))
        val g = ModelCatalog.parse(
            AiProvider.GEMINI,
            """{"models":[{"name":"models/gemini-x-flash","supportedGenerationMethods":["generateContent"]},{"name":"models/embed","supportedGenerationMethods":["embedContent"]}]}""",
        )
        assertEquals(listOf("gemini-x-flash"), g)
    }

    @Test
    fun speechGoesOnlyToCompaniesThatHear() {
        val claude = AiConnection("c", "Claude", AiProvider.CLAUDE, models = listOf("claude-haiku-5-5"))
        val gemini = AiConnection("g", "Gemini", AiProvider.GEMINI, models = listOf("gemini-3.1-flash-lite", "gemini-3.5-transcribe", "gemini-transcribe-1"))
        val mine = RouteStep("g", "gemini-3.1-flash-lite")
        // The user's own choice is kept; Claude in the list is passed over.
        assertEquals(listOf(mine), AiSetup(listOf(claude, gemini), mapOf(AiTask.TRANSCRIBE to listOf(RouteStep("c", "claude-haiku-5-5"), mine))).speechSteps())
        assertEquals(listOf(RouteStep("g", "gemini-transcribe-1")), AiSetup(listOf(claude, gemini)).speechSteps())
        assertEquals(emptyList<RouteStep>(), AiSetup(listOf(claude)).speechSteps())
        assertEquals(null, ModelCatalog.suggest(claude, AiTask.TRANSCRIBE))
        assertEquals(listOf(gemini), AiSetup(listOf(claude, gemini)).connectionsFor(AiTask.TRANSCRIBE))
        assertEquals(listOf(claude, gemini), AiSetup(listOf(claude, gemini)).connectionsFor(AiTask.INBOX))
    }

    @Test
    fun silentClipIsWholeAacFrames() {
        val b = SilentClip.bytes
        var i = 0
        while (i < b.size) {
            // Each ADTS frame starts with twelve set bits and says how long it is.
            assertEquals(0xFF, b[i].toInt() and 0xFF)
            assertEquals(0xF0, b[i + 1].toInt() and 0xF0)
            i += ((b[i + 3].toInt() and 3) shl 11) or ((b[i + 4].toInt() and 0xFF) shl 3) or ((b[i + 5].toInt() and 0xFF) shr 5)
        }
        assertEquals(b.size, i)
    }
}
