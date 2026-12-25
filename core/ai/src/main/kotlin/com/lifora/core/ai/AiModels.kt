package com.lifora.core.ai

import kotlinx.serialization.Serializable

/** The AI companies Lifora can talk to. The user brings their own API key. */
enum class AiProvider(val defaultModel: String, val suggestedModels: List<String>, val keyUrl: String) {
    CLAUDE("claude-opus-5-5", listOf("claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5"), "https://platform.claude.com/settings/keys"),
    OPENAI("", emptyList(), "https://platform.openai.com/api-keys"),
    GEMINI("", emptyList(), "https://aistudio.google.com/apikey"),
    // Free models checked on 2026-12-05 with Bangla answers and tool calls; busy ones are skipped automatically.
    OPENROUTER(
        "nvidia/nemotron-3-ultra-550b-a55b:free",
        listOf(
            "nvidia/nemotron-3-ultra-550b-a55b:free", "nvidia/nemotron-3.5-super-vl:free", "baidu/ernie-5.5-flash-preview:free",
            "google/gemma-4-31b-it:free", "google/gemma-4-26b-a4b-it:free",
        ),
        "https://openrouter.ai/keys",
    ),
}

/** A function the model may call; [schema] is a JSON Schema object for its arguments. */
data class ToolSpec(val name: String, val description: String, val schema: kotlinx.serialization.json.JsonObject)

/** One finished turn of the conversation as shown to the user (tool calls are not replayed). */
@Serializable
data class ChatTurn(val role: String, val text: String)

data class ChatResult(
    val text: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val toolCalls: Int,
    /** Set when the provider declined to answer (safety refusal). */
    val refused: Boolean = false,
)

class AiException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { NO_KEY, BAD_KEY, RATE_LIMIT, NETWORK, SERVER, BAD_MODEL }
}

/** Runs [name] with JSON [argumentsJson] locally and returns the text result for the model. */
fun interface ToolExecutor {
    suspend fun run(name: String, argumentsJson: String): String
}

interface ChatProvider {
    /** Sends the conversation, runs tool calls locally until the model answers (at most [maxSteps] rounds). */
    suspend fun chat(
        model: String,
        apiKey: String,
        system: String,
        history: List<ChatTurn>,
        tools: List<ToolSpec>,
        executor: ToolExecutor,
        maxSteps: Int = 8,
        /** Short, simple jobs (sorting a note): think less, cost less. */
        lowEffort: Boolean = false,
    ): ChatResult

    /** One question about a JPEG image (receipts, Bangla text in photos). */
    suspend fun vision(model: String, apiKey: String, system: String, prompt: String, jpeg: ByteArray): ChatResult

    /** Writes down recorded speech (empty text: nobody spoke). Only providers in [AiSetup.HEARS] can. */
    suspend fun transcribe(model: String, apiKey: String, audio: ByteArray, mimeType: String, language: String, names: List<String> = emptyList()): ChatResult =
        throw AiException(AiException.Kind.BAD_MODEL, "This provider cannot transcribe audio")
}

/** Price per million tokens (input, output) in USD for the Claude models offered, to show an estimate. */
object AiPrices {
    private val prices = mapOf(
        "claude-opus-5-6" to (4.0 to 20.0),
        "claude-sonnet-5-6" to (2.0 to 10.0),
        "claude-opus-5-5" to (4.0 to 20.0),
        "claude-sonnet-5-5" to (2.0 to 10.0),
        "claude-haiku-5-5" to (0.10 to 0.50),
    )

    fun estimateUsd(model: String, input: Long, output: Long): Double? =
        prices[model]?.let { (i, o) -> input / 1_000_000.0 * i + output / 1_000_000.0 * o }
}
