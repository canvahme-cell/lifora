package com.lifora.core.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** What the AI is used for; each has its own ordered list of models to try. */
@Serializable
enum class AiTask { INBOX, VISION, ASSISTANT, TRANSCRIBE }

/**
 * One saved AI account: a company (or a third-party service speaking its format), an optional base URL, the key
 * (stored separately, encrypted) and the models it offers.
 */
@Serializable
data class AiConnection(
    val id: String,
    val name: String,
    val provider: AiProvider,
    /** Empty = the provider's official address. For third-party services, e.g. https://api.example.com */
    val baseUrl: String = "",
    val models: List<String> = emptyList(),
    /** Stop using this connection when this month's estimated spend reaches it (0 = no limit). */
    val monthlyCapUsd: Double = 0.0,
)

@Serializable
data class RouteStep(val connectionId: String, val model: String)

@Serializable
data class AiSetup(val connections: List<AiConnection> = emptyList(), val routes: Map<AiTask, List<RouteStep>> = emptyMap()) {
    fun connection(id: String) = connections.firstOrNull { it.id == id }
    fun route(task: AiTask) = routes[task].orEmpty()

    /**
     * Models to write down speech with: the Voice list, without companies that cannot hear audio (asking them would
     * only fail). With none left, every account that can hear, with its suggested model.
     */
    fun speechSteps(): List<RouteStep> =
        route(AiTask.TRANSCRIBE).filter { connection(it.connectionId)?.provider in HEARS }.ifEmpty {
            connections.filter { it.provider in HEARS }.mapNotNull { c -> ModelCatalog.suggest(c, AiTask.TRANSCRIBE)?.let { RouteStep(c.id, it) } }
        }

    /** Accounts that can do [task] at all: only some can hear audio. */
    fun connectionsFor(task: AiTask) = if (task == AiTask.TRANSCRIBE) connections.filter { it.provider in HEARS } else connections

    companion object {
        /** Companies whose models Lifora can send audio to. */
        val HEARS = setOf(AiProvider.GEMINI)
    }
}

object AiEndpoints {
    fun clean(base: String) = base.trim().trimEnd('/')

    /** Claude SDK base: the host, without /v1. */
    fun claudeBase(base: String): String? = clean(base).removeSuffix("/v1").takeIf { it.isNotEmpty() }

    /** OpenAI-style chat URL from any base the user pastes. */
    fun openAiChat(base: String, default: String): String {
        val b = clean(base)
        return when {
            b.isEmpty() -> default
            b.endsWith("/chat/completions") -> b
            b.endsWith("/v1") || b.endsWith("/api/v1") -> "$b/chat/completions"
            else -> "$b/v1/chat/completions"
        }
    }

    fun modelsUrl(c: AiConnection): String = when (c.provider) {
        AiProvider.CLAUDE -> (claudeBase(c.baseUrl) ?: "https://api.anthropic.com") + "/v1/models?limit=1000"
        AiProvider.OPENROUTER -> openAiChat(c.baseUrl, "https://openrouter.ai/api/v1/chat/completions").removeSuffix("/chat/completions") + "/models"
        AiProvider.OPENAI -> openAiChat(c.baseUrl, "https://api.openai.com/v1/chat/completions").removeSuffix("/chat/completions") + "/models"
        AiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000"
    }
}

/** Reads which models a key can use, so the user picks from a list instead of typing names. */
object ModelCatalog {
    private val http = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    fun fetch(c: AiConnection, key: String): List<String> {
        val b = Request.Builder().url(AiEndpoints.modelsUrl(c))
        when (c.provider) {
            AiProvider.CLAUDE -> b.header("x-api-key", key).header("anthropic-version", "2023-06-01")
            AiProvider.GEMINI -> b.header("x-goog-api-key", key)
            else -> b.header("Authorization", "Bearer $key")
        }
        http.newCall(b.get().build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            when {
                r.code == 401 || r.code == 403 -> throw AiException(AiException.Kind.BAD_KEY, text.take(200))
                !r.isSuccessful -> throw AiException(AiException.Kind.SERVER, "HTTP ${r.code}")
            }
            return parse(c.provider, text)
        }
    }

    fun parse(provider: AiProvider, body: String): List<String> {
        val o = json.parseToJsonElement(body).jsonObject
        return if (provider == AiProvider.GEMINI) {
            o["models"]?.jsonArray.orEmpty().map { it.jsonObject }
                .filter { m -> m["supportedGenerationMethods"]?.jsonArray?.any { it.jsonPrimitive.content == "generateContent" } != false }
                .mapNotNull { it["name"]?.jsonPrimitive?.content?.removePrefix("models/") }
        } else {
            o["data"]?.jsonArray.orEmpty().mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.content }.filter { "[" !in it }
        }.distinct()
    }

    /** A sensible first model for each task on a new connection: cheap first, free first where possible. */
    fun suggest(c: AiConnection, task: AiTask): String? {
        val m = c.models
        fun first(vararg parts: String) = parts.firstNotNullOfOrNull { p -> m.firstOrNull { p in it } }
        if (task == AiTask.TRANSCRIBE) {
            // Tried on 2026-12-24 with Bangla speech: the first was fastest, exact, and stays quiet when nobody speaks.
            return if (c.provider in AiSetup.HEARS) first("gemini-transcribe", "3.1-flash-lite", "flash-lite", "flash") else null
        }
        return when (c.provider) {
            AiProvider.CLAUDE -> first("haiku-5", "haiku", "sonnet-5-5", "sonnet") ?: AiProvider.CLAUDE.suggestedModels.last()
            AiProvider.OPENROUTER -> when (task) {
                AiTask.VISION -> first("nemotron-3.5-super-vl:free", "gemma-4-31b-it:free", ":free")
                else -> first("nemotron-3-ultra", "nemotron-3.5-super-vl:free", ":free")
            } ?: AiProvider.OPENROUTER.defaultModel
            AiProvider.GEMINI -> first("flash-lite", "flash")
            AiProvider.OPENAI -> first("mini", "nano")
        }
    }
}
