package com.lifora.core.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each provider: the model asks for a tool, the tool runs on the phone, the model answers with its result. */
class ProvidersTest {
    private val server = MockWebServer().apply { start() }
    private val tool = ToolSpec("search", "Search", Json.parseToJsonElement("""{"type":"object","properties":{"query":{"type":"string"}},"required":["query"]}""").jsonObject)
    private val calls = ArrayList<String>()
    private val executor = ToolExecutor { name, args -> calls += "$name $args"; "[[record:r1]] PRODUCT · Fresh milk · 90 BDT" }

    @After
    fun stop() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun claudeRunsToolsThroughTheSdk() = runBlocking {
        server.enqueue(json("""{"id":"m1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[{"type":"tool_use","id":"tu1","name":"search","input":{"query":"milk"}}],"stop_reason":"tool_use","stop_sequence":null,"usage":{"input_tokens":100,"output_tokens":20}}"""))
        server.enqueue(json("""{"id":"m2","type":"message","role":"assistant","model":"claude-opus-5-5","content":[{"type":"text","text":"Milk was 90 BDT [[record:r1]]."}],"stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":150,"output_tokens":30}}"""))
        val p = ClaudeProvider().apply { baseUrl = server.url("/").toString().trimEnd('/') }
        val r = p.chat("claude-opus-5-5", "sk-test", "sys", listOf(ChatTurn("user", "milk price?")), listOf(tool), executor)
        assertEquals("Milk was 90 BDT [[record:r1]].", r.text)
        assertEquals(250L, r.inputTokens)
        assertEquals(1, r.toolCalls)
        assertTrue(calls.single().startsWith("search"))
        val first = server.takeRequest()
        // The user's own key is what authenticates the request.
        assertTrue(first.getHeader("x-api-key") == "sk-test" || first.getHeader("Authorization") == "Bearer sk-test")
        assertTrue(first.getHeader("anthropic-beta")!!.contains("server-side-fallback-2026-07-01"))
        val body = first.body.readUtf8()
        assertTrue(body.contains("\"fallbacks\":\"default\""))
        assertTrue(body.contains("\"name\":\"search\""))
        val second = server.takeRequest().body.readUtf8()
        assertTrue(second.contains("tool_result") && second.contains("tu1"))
    }

    @Test
    fun claudeRefusalIsReported() = runBlocking {
        server.enqueue(json("""{"id":"m1","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],"stop_reason":"refusal","stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":0}}"""))
        val p = ClaudeProvider().apply { baseUrl = server.url("/").toString().trimEnd('/') }
        assertTrue(p.chat("claude-opus-5-5", "k", "s", listOf(ChatTurn("user", "x")), emptyList(), executor).refused)
    }

    @Test
    fun geminiWritesDownSpeech() = runBlocking {
        server.enqueue(json("""{"candidates":[{"content":{"parts":[{"text":" আজ ৫৫০ টাকা খরচ "}]}}],"usageMetadata":{"promptTokenCount":204,"candidatesTokenCount":18}}"""))
        // Nobody spoke: the model answers without any words.
        server.enqueue(json("""{"candidates":[{"content":{"role":"model"}}],"usageMetadata":{"promptTokenCount":180}}"""))
        val p = GeminiProvider().apply { base = server.url("/").toString().trimEnd('/') }
        val r = p.transcribe("gemini-transcribe-1", "key", byteArrayOf(1, 2, 3), "audio/aac", "Bangla")
        assertEquals("আজ ৫৫০ টাকা খরচ", r.text)
        assertEquals(204L, r.inputTokens)
        val req = server.takeRequest()
        assertEquals("key", req.getHeader("x-goog-api-key"))
        assertTrue(req.path!!.endsWith("/models/gemini-transcribe-1:generateContent"))
        assertTrue(req.body.readUtf8().contains(""""mime_type":"audio/aac","data":"AQID""""))
        assertEquals("", p.transcribe("gemini-transcribe-1", "key", byteArrayOf(1), "audio/aac", "Bangla").text)
    }

    @Test
    fun openAiCompatibleToolLoop() = runBlocking {
        server.enqueue(json("""{"choices":[{"message":{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"search","arguments":"{\"query\":\"milk\"}"}}]}}],"usage":{"prompt_tokens":50,"completion_tokens":10}}"""))
        server.enqueue(json("""{"choices":[{"message":{"role":"assistant","content":"90 BDT"}}],"usage":{"prompt_tokens":60,"completion_tokens":5}}"""))
        val p = OpenAiCompatibleProvider(server.url("/v1/chat/completions").toString())
        val r = p.chat("some-model", "key", "sys", listOf(ChatTurn("user", "milk?")), listOf(tool), executor)
        assertEquals("90 BDT", r.text)
        assertEquals(110L, r.inputTokens)
        assertEquals("Bearer key", server.takeRequest().getHeader("Authorization"))
        assertTrue(server.takeRequest().body.readUtf8().contains("\"tool_call_id\":\"c1\""))
    }

    @Test
    fun openRouterFreeModelFallsBackAndRetriesWhenBusy() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"code":429,"message":"rate-limited upstream"}}"""))
        server.enqueue(json("""{"model":"nvidia/nemotron-3.5-super-vl:free","choices":[{"message":{"role":"assistant","content":"ঠিক আছে"}}]}"""))
        val p = OpenRouterProvider(server.url("/api/v1/chat/completions").toString())
        val r = p.chat("google/gemma-4-26b-a4b-it:free", "key", "sys", listOf(ChatTurn("user", "x")), emptyList(), executor)
        assertEquals("ঠিক আছে", r.text)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"models\":[\"google/gemma-4-26b-a4b-it:free\",\"nvidia/nemotron-3-ultra-550b-a55b:free\",\"nvidia/nemotron-3.5-super-vl:free\"]"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun paidModelHasNoFallbackList() = runBlocking {
        server.enqueue(json("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}"""))
        OpenRouterProvider(server.url("/x").toString()).chat("openai/gpt-5", "k", "s", listOf(ChatTurn("user", "x")), emptyList(), executor)
        assertTrue(!server.takeRequest().body.readUtf8().contains("\"models\""))
    }

    @Test
    fun badKeyBecomesAFriendlyError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        val p = OpenAiCompatibleProvider(server.url("/x").toString())
        val e = runCatching { p.chat("m", "bad", "s", listOf(ChatTurn("user", "x")), emptyList(), executor) }.exceptionOrNull()
        assertEquals(AiException.Kind.BAD_KEY, (e as AiException).kind)
    }
}

class InboxSorterParseTest {
    @org.junit.Test
    fun parsesJsonWrappedInText() {
        val s = InboxSorter
        val p = s.parse("Sure:\n{\"kind\":\"expense\",\"title\":\"বাজার\",\"amount\":850,\"date\":\"2026-12-05\"}")!!
        org.junit.Assert.assertEquals("EXPENSE", p.kind)
        org.junit.Assert.assertEquals(850.0, p.amount!!, 0.0)
        org.junit.Assert.assertEquals(java.time.LocalDate.of(2026, 12, 5), p.dueDate)
        org.junit.Assert.assertEquals("NOTE", s.parse("{\"kind\":\"weird\"}")!!.kind)
        org.junit.Assert.assertNull(s.parse("no json"))
    }
}
