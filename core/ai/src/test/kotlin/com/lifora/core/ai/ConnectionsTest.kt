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
}
