package com.lifora.core.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

private val JSON = Json { ignoreUnknownKeys = true }
private val MEDIA = "application/json".toMediaType()

internal val http: OkHttpClient by lazy {
    OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()
}

/** [timeoutSeconds] limits the whole request, for work the user is waiting for; 0 = no such limit. */
internal fun post(url: String, headers: Map<String, String>, body: JsonObject, timeoutSeconds: Long = 0): JsonObject {
    val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }
        .post(body.toString().toRequestBody(MEDIA)).build()
    val res = try {
        http.newCall(req).apply { timeout().timeout(timeoutSeconds, TimeUnit.SECONDS) }.execute()
    } catch (e: IOException) {
        throw AiException(AiException.Kind.NETWORK, e.message.orEmpty())
    }
    res.use {
        val text = it.body?.string().orEmpty()
        when (it.code) {
            in 200..299 -> return JSON.parseToJsonElement(text).jsonObject
            401, 403 -> throw AiException(AiException.Kind.BAD_KEY, text.take(300))
            404 -> throw AiException(AiException.Kind.BAD_MODEL, text.take(300))
            429 -> throw AiException(AiException.Kind.RATE_LIMIT, text.take(300))
            else -> throw AiException(AiException.Kind.SERVER, "HTTP ${it.code}: ${text.take(300)}")
        }
    }
}

/** How each service is told not to think first, the best way at the front. */
private fun quiet(url: String, model: String): List<JsonObject> {
    fun json(s: String) = JSON.parseToJsonElement(s).jsonObject
    val nvidia = json("""{"chat_template_kwargs":{"enable_thinking":false}}""")
    return when {
        "openrouter.ai" in url -> listOf(json("""{"reasoning":{"enabled":false}}"""), json("""{"reasoning":{"effort":"low"}}"""))
        "nvidia.com" in url || "nemotron" in model.lowercase() -> listOf(nvidia)
        else -> listOf(json("""{"reasoning_effort":"none"}"""), json("""{"reasoning_effort":"low"}"""))
    }
}

private val GEMINI_QUIET = listOf("""{"thinkingLevel":"minimal"}""", """{"thinkingBudget":0}""").map { JSON.parseToJsonElement("""{"generationConfig":{"thinkingConfig":$it}}""").jsonObject }

/** Which of the ways a model took, by address and model, so that a refused one is tried only once. */
private val taken = java.util.concurrent.ConcurrentHashMap<String, Int>()

/** Sends with the first of [ways] that the service accepts; with none of them when it knows none. */
private fun withoutThinking(url: String, model: String, ways: List<JsonObject>, send: (JsonObject) -> JsonObject): JsonObject {
    if (ways.isEmpty()) return send(JsonObject(emptyMap()))
    var i = taken["$url|$model"] ?: 0
    while (true) {
        try {
            return send(ways.getOrNull(i) ?: JsonObject(emptyMap())).also { taken["$url|$model"] = i }
        } catch (e: AiException) {
            val refused = e.kind == AiException.Kind.SERVER && (e.message.orEmpty().startsWith("HTTP 400") || e.message.orEmpty().startsWith("HTTP 422"))
            if (!refused || i >= ways.size) throw e
            i++
        }
    }
}

/** OpenAI chat-completions format, also used by OpenRouter. */
open class OpenAiCompatibleProvider(private val url: String, private val extraHeaders: Map<String, String> = emptyMap()) : ChatProvider {
    /** Models to try after [model] when it is busy (OpenRouter switches by itself within one request). */
    protected open fun fallbacks(model: String, vision: Boolean): List<String> = emptyList()

    private fun JsonObjectBuilder.models(model: String, vision: Boolean) {
        put("model", model)
        val list = (listOf(model) + fallbacks(model, vision)).distinct().take(3)
        if (list.size > 1) put("models", buildJsonArray { list.forEach { add(JsonPrimitive(it)) } })
    }

    /** One quick retry when the service is busy (HTTP 429), then give up with RATE_LIMIT. */
    private suspend fun <T> retryBusy(block: () -> T): T = try {
        block()
    } catch (e: AiException) {
        if (e.kind != AiException.Kind.RATE_LIMIT) throw e
        kotlinx.coroutines.delay(2_500)
        block()
    }

    override suspend fun vision(model: String, apiKey: String, system: String, prompt: String, jpeg: ByteArray): ChatResult =
        withContext(Dispatchers.IO) {
            retryBusy { openAiVision(url, mapOf("Authorization" to "Bearer $apiKey") + extraHeaders, system, prompt, jpeg) { models(model, true) } }
        }

    override suspend fun chat(
        model: String,
        apiKey: String,
        system: String,
        history: List<ChatTurn>,
        tools: List<ToolSpec>,
        executor: ToolExecutor,
        maxSteps: Int,
        lowEffort: Boolean,
        same: List<Int>,
    ): ChatResult = withContext(Dispatchers.IO) {
        val messages = ArrayList<JsonElement>()
        messages += buildJsonObject { put("role", "system"); put("content", system) }
        history.forEach { t -> messages += buildJsonObject { put("role", if (t.role == "user") "user" else "assistant"); put("content", t.text) } }
        val toolJson = buildJsonArray {
            tools.forEach { t ->
                add(buildJsonObject {
                    put("type", "function")
                    put("function", buildJsonObject { put("name", t.name); put("description", t.description); put("parameters", t.schema) })
                })
            }
        }
        var inT = 0L
        var outT = 0L
        var kept = 0L
        var calls = 0
        repeat(maxSteps) {
            val body = buildJsonObject {
                models(model, false)
                put("messages", JsonArray(messages))
                if (tools.isNotEmpty()) put("tools", toolJson)
            }
            val res = retryBusy { withoutThinking(url, model, if (lowEffort) quiet(url, model) else emptyList()) { post(url, mapOf("Authorization" to "Bearer $apiKey") + extraHeaders, JsonObject(body + it)) } }
            res["usage"]?.jsonObject?.let { u ->
                inT += u["prompt_tokens"]?.jsonPrimitive?.longOrNull ?: 0
                kept += (u["prompt_tokens_details"] as? JsonObject)?.get("cached_tokens")?.jsonPrimitive?.longOrNull ?: 0
                outT += u["completion_tokens"]?.jsonPrimitive?.longOrNull ?: 0
            }
            val msg = res["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject
                ?: throw AiException(AiException.Kind.SERVER, "Empty reply")
            val toolCalls = msg["tool_calls"] as? JsonArray
            if (toolCalls.isNullOrEmpty()) {
                return@withContext ChatResult(msg["content"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(), inT, outT, calls, keptTokens = kept)
            }
            messages += msg
            toolCalls.forEach { c ->
                val call = c.jsonObject
                val fn = call["function"]!!.jsonObject
                calls++
                val out = runCatching { executor.run(fn["name"]!!.jsonPrimitive.content, fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}") }
                messages += buildJsonObject {
                    put("role", "tool")
                    put("tool_call_id", call["id"]!!.jsonPrimitive.content)
                    put("content", out.getOrElse { "Error: " + it.message })
                }
            }
        }
        ChatResult("", inT, outT, calls, keptTokens = kept)
    }
}

/** Vision for OpenAI-style APIs: the image goes in as a data URL. */
private fun openAiVision(url: String, headers: Map<String, String>, system: String, prompt: String, jpeg: ByteArray, model: JsonObjectBuilder.() -> Unit): ChatResult {
    val b64 = java.util.Base64.getEncoder().encodeToString(jpeg)
    val body = buildJsonObject {
        model()
        put("messages", buildJsonArray {
            add(buildJsonObject { put("role", "system"); put("content", system) })
            add(buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    add(buildJsonObject { put("type", "text"); put("text", prompt) })
                    add(buildJsonObject { put("type", "image_url"); put("image_url", buildJsonObject { put("url", "data:image/jpeg;base64,$b64") }) })
                })
            })
        })
    }
    val res = post(url, headers, body)
    val u = res["usage"]?.jsonObject
    val text = res["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull.orEmpty()
    return ChatResult(text.trim(), u?.get("prompt_tokens")?.jsonPrimitive?.longOrNull ?: 0, u?.get("completion_tokens")?.jsonPrimitive?.longOrNull ?: 0, 0)
}

class OpenAiProvider @Inject constructor() : OpenAiCompatibleProvider("https://api.openai.com/v1/chat/completions")

class OpenRouterProvider(url: String) : OpenAiCompatibleProvider(url, mapOf("X-Title" to "Lifora")) {
    @Inject constructor() : this("https://openrouter.ai/api/v1/chat/completions")

    // Free models are shared by everyone and often busy for a while: list two more free ones to fall back to.
    override fun fallbacks(model: String, vision: Boolean): List<String> =
        if (!model.endsWith(":free")) emptyList() else if (vision) FREE_VISION else FREE_CHAT

    companion object {
        val FREE_CHAT = listOf("nvidia/nemotron-3-ultra-550b-a55b:free", "nvidia/nemotron-3.5-super-vl:free", "baidu/ernie-5.5-flash-preview:free")
        val FREE_VISION = listOf("nvidia/nemotron-3.5-super-vl:free", "google/gemma-4-31b-it:free", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free")
    }
}

/** Google Gemini generateContent with function calling. */
class GeminiProvider @Inject constructor() : ChatProvider {
    /** Changed only by tests. */
    internal var base = "https://generativelanguage.googleapis.com"

    override suspend fun vision(model: String, apiKey: String, system: String, prompt: String, jpeg: ByteArray): ChatResult = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("systemInstruction", buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) }) })
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("inline_data", buildJsonObject { put("mime_type", "image/jpeg"); put("data", java.util.Base64.getEncoder().encodeToString(jpeg)) }) })
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
        }
        val res = post("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", mapOf("x-goog-api-key" to apiKey), body)
        val u = res["usageMetadata"]?.jsonObject
        val parts = res["candidates"]?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray.orEmpty()
        ChatResult(
            parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("").trim(),
            u?.get("promptTokenCount")?.jsonPrimitive?.longOrNull ?: 0, u?.get("candidatesTokenCount")?.jsonPrimitive?.longOrNull ?: 0, 0,
        )
    }

    override suspend fun transcribe(model: String, apiKey: String, audio: ByteArray, mimeType: String, language: String, names: List<String>): ChatResult = withContext(Dispatchers.IO) {
        val prompt = "Transcribe the speech in this audio exactly as spoken. The speaker uses $language, possibly mixed with English words. " +
            "Write Bangla words in Bangla script (never Devanagari). Write user names, passwords, email addresses, web addresses and codes in Latin letters and digits. " +
            (if (names.isEmpty()) "" else "Names this speaker uses, spelled as they want them: ${names.joinToString(", ")}. When a spoken word is one of these, write it that way; write every other name exactly as it sounds, and never add a name that was not spoken. ") +
            "Output only the words spoken: no quotes, notes, timestamps or translation. If nobody speaks, output nothing."
        val body = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("inline_data", buildJsonObject { put("mime_type", mimeType); put("data", java.util.Base64.getEncoder().encodeToString(audio)) }) })
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
        }
        val res = post("$base/v1beta/models/$model:generateContent", mapOf("x-goog-api-key" to apiKey), body, timeoutSeconds = 45)
        val u = res["usageMetadata"]?.jsonObject
        val parts = res["candidates"]?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray.orEmpty()
        ChatResult(
            parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("").trim(),
            u?.get("promptTokenCount")?.jsonPrimitive?.longOrNull ?: 0, u?.get("candidatesTokenCount")?.jsonPrimitive?.longOrNull ?: 0, 0,
        )
    }

    override suspend fun chat(
        model: String,
        apiKey: String,
        system: String,
        history: List<ChatTurn>,
        tools: List<ToolSpec>,
        executor: ToolExecutor,
        maxSteps: Int,
        lowEffort: Boolean,
        same: List<Int>,
    ): ChatResult = withContext(Dispatchers.IO) {
        val contents = ArrayList<JsonElement>()
        history.forEach { t ->
            contents += buildJsonObject {
                put("role", if (t.role == "user") "user" else "model")
                put("parts", buildJsonArray { add(buildJsonObject { put("text", t.text) }) })
            }
        }
        val toolJson = buildJsonArray {
            add(buildJsonObject {
                put("functionDeclarations", buildJsonArray {
                    tools.forEach { t -> add(buildJsonObject { put("name", t.name); put("description", t.description); put("parameters", t.schema) }) }
                })
            })
        }
        var inT = 0L
        var outT = 0L
        var kept = 0L
        var calls = 0
        repeat(maxSteps) {
            val body = buildJsonObject {
                put("systemInstruction", buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", system) }) }) })
                put("contents", JsonArray(contents))
                if (tools.isNotEmpty()) put("tools", toolJson)
            }
            val url = "$base/v1beta/models/$model:generateContent"
            val res = withoutThinking(url, model, if (lowEffort) GEMINI_QUIET else emptyList()) { post(url, mapOf("x-goog-api-key" to apiKey), JsonObject(body + it)) }
            res["usageMetadata"]?.jsonObject?.let { u ->
                inT += u["promptTokenCount"]?.jsonPrimitive?.longOrNull ?: 0
                kept += u["cachedContentTokenCount"]?.jsonPrimitive?.longOrNull ?: 0
                outT += u["candidatesTokenCount"]?.jsonPrimitive?.longOrNull ?: 0
            }
            val cand = res["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            if (cand?.get("finishReason")?.jsonPrimitive?.contentOrNull == "SAFETY") return@withContext ChatResult("", inT, outT, calls, refused = true)
            val content = cand?.get("content")?.jsonObject ?: throw AiException(AiException.Kind.SERVER, "Empty reply")
            val parts = content["parts"]?.jsonArray.orEmpty().map { it.jsonObject }
            val fnCalls = parts.mapNotNull { it["functionCall"]?.jsonObject }
            if (fnCalls.isEmpty()) {
                return@withContext ChatResult(parts.mapNotNull { it["text"]?.jsonPrimitive?.contentOrNull }.joinToString("").trim(), inT, outT, calls, keptTokens = kept)
            }
            contents += content
            contents += buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    fnCalls.forEach { fc ->
                        calls++
                        val name = fc["name"]!!.jsonPrimitive.content
                        val out = runCatching { executor.run(name, (fc["args"] ?: JsonObject(emptyMap())).toString()) }
                        add(buildJsonObject {
                            put("functionResponse", buildJsonObject {
                                put("name", name)
                                put("response", buildJsonObject { put("result", JsonPrimitive(out.getOrElse { "Error: " + it.message })) })
                            })
                        })
                    }
                })
            }
        }
        ChatResult("", inT, outT, calls, keptTokens = kept)
    }
}
