package com.lifora.core.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.anthropic.models.messages.ThinkingConfigDisabled
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolResultBlockParam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

/**
 * Claude through the official Anthropic Java SDK. Tool calls are run on the phone and their results sent back;
 * the full assistant content (thinking blocks included) is passed back unchanged inside a turn.
 */
class ClaudeProvider @Inject constructor() : ChatProvider {
    private var cached: Pair<String, AnthropicClient>? = null

    /** Only changed by tests (a local fake server). */
    internal var baseUrl: String? = null

    private fun client(key: String): AnthropicClient =
        cached?.takeIf { it.first == key }?.second
            ?: AnthropicOkHttpClient.builder().apiKey(key).maxRetries(2)
                .apply { baseUrl?.let { baseUrl(it) } }
                .build().also { cached = key to it }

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
        val client = client(apiKey)
        val messages = ArrayList<MessageParam>()
        history.forEach { t ->
            messages += if (t.role == "user") MessageParam.ofUser(t.text) else MessageParam.ofAssistant(t.text)
        }
        val sdkTools = tools.map { it.toSdk() }
        var inTokens = 0L
        var outTokens = 0L
        var kept = 0L
        var newlyKept = 0L
        var calls = 0
        repeat(maxSteps) {
            val params = MessageCreateParams.builder()
                .model(model)
                // A quick answer is short; one that thinks on and on is cut off and asked again, rather than paid for to the end.
                .maxTokens(if (lowEffort) 4000L else 16000L)
                .systemOfTextBlockParams(blocks(system, same))
                .messages(messages)
                .apply { if (sdkTools.isNotEmpty()) tools(sdkTools.map { com.anthropic.models.messages.ToolUnion.ofTool(it) }) }
                .outputConfig(OutputConfig.builder().effort(if (lowEffort) OutputConfig.Effort.LOW else OutputConfig.Effort.MEDIUM).build())
                // Hidden thinking is most of what a simple answer costs and takes; it is for what has to be put right.
                .apply { if (lowEffort && canSkipThinking(model)) thinking(ThinkingConfigDisabled.builder().build()) }
                // A refused request is re-run server-side on Anthropic's recommended fallback model.
                .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                .build()
            val response = try {
                client.messages().create(params)
            } catch (e: UnauthorizedException) {
                throw AiException(AiException.Kind.BAD_KEY, e.message.orEmpty())
            } catch (e: PermissionDeniedException) {
                throw AiException(AiException.Kind.BAD_KEY, e.message.orEmpty())
            } catch (e: NotFoundException) {
                throw AiException(AiException.Kind.BAD_MODEL, e.message.orEmpty())
            } catch (e: RateLimitException) {
                throw AiException(AiException.Kind.RATE_LIMIT, e.message.orEmpty())
            } catch (e: AnthropicServiceException) {
                throw AiException(AiException.Kind.SERVER, e.message.orEmpty())
            } catch (e: AnthropicIoException) {
                throw AiException(AiException.Kind.NETWORK, e.message.orEmpty())
            }
            // What the cache had or took is counted apart by Claude; here "in" is all that was sent.
            val fromCache = response.usage().cacheReadInputTokens().orElse(0L)
            val toCache = response.usage().cacheCreationInputTokens().orElse(0L)
            kept += fromCache
            newlyKept += toCache
            inTokens += sent(response.usage().inputTokens(), fromCache + toCache, system, same, history.takeIf { sdkTools.isEmpty() && !baseUrl.isNullOrBlank() })
            outTokens += response.usage().outputTokens()
            val stop = response.stopReason().orElse(null)
            if (stop == StopReason.REFUSAL) return@withContext ChatResult("", inTokens, outTokens, calls, refused = true, keptTokens = kept, newlyKeptTokens = newlyKept)
            val toolUses = response.content().mapNotNull { it.toolUse().orElse(null) }
            if (stop != StopReason.TOOL_USE || toolUses.isEmpty()) {
                val text = response.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("\n").trim()
                // Some third-party services report their limit as an ordinary answer that cost nothing. It is not one.
                if (text.isNotEmpty() && response.usage().outputTokens() == 0L) throw AiException(AiException.Kind.RATE_LIMIT, text.take(200))
                return@withContext ChatResult(text, inTokens, outTokens, calls, keptTokens = kept, newlyKeptTokens = newlyKept)
            }
            messages += response.toParam()
            val results = toolUses.map { use ->
                calls++
                val output = runCatching { executor.run(use.name(), use._input().toString()) }
                ContentBlockParam.ofToolResult(
                    ToolResultBlockParam.builder()
                        .toolUseId(use.id())
                        .content(output.getOrElse { "Error: " + it.message })
                        .isError(output.isFailure)
                        .build(),
                )
            }
            messages += MessageParam.ofUserOfContentBlockParams(results)
        }
        ChatResult("", inTokens, outTokens, calls, keptTokens = kept, newlyKeptTokens = newlyKept)
    }

    override suspend fun vision(model: String, apiKey: String, system: String, prompt: String, jpeg: ByteArray): ChatResult = withContext(Dispatchers.IO) {
        val image = com.anthropic.models.messages.Base64ImageSource.builder()
            .data(java.util.Base64.getEncoder().encodeToString(jpeg))
            .mediaType(com.anthropic.models.messages.Base64ImageSource.MediaType.IMAGE_JPEG)
            .build()
        val params = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .system(system)
            .messages(listOf(MessageParam.ofUserOfContentBlockParams(listOf(ContentBlockParam.ofImage(image), ContentBlockParam.ofText(prompt)))))
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
            .build()
        val response = try {
            client(apiKey).messages().create(params)
        } catch (e: UnauthorizedException) {
            throw AiException(AiException.Kind.BAD_KEY, e.message.orEmpty())
        } catch (e: NotFoundException) {
            throw AiException(AiException.Kind.BAD_MODEL, e.message.orEmpty())
        } catch (e: RateLimitException) {
            throw AiException(AiException.Kind.RATE_LIMIT, e.message.orEmpty())
        } catch (e: AnthropicServiceException) {
            throw AiException(AiException.Kind.SERVER, e.message.orEmpty())
        } catch (e: AnthropicIoException) {
            throw AiException(AiException.Kind.NETWORK, e.message.orEmpty())
        }
        val refused = response.stopReason().orElse(null) == StopReason.REFUSAL
        val text = if (refused) "" else response.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("\n").trim()
        ChatResult(text, response.usage().inputTokens(), response.usage().outputTokens(), 0, refused)
    }

    /**
     * All tokens of one call. Claude counts what its cache had apart from [plain]; some other services that speak its
     * language count it in [plain] as well, and adding it up would show nearly twice what was sent. Which one it is shows
     * in the size of [plain] beside [kept], as we know how much of the text was kept. [turns] is null where that is sure.
     */
    internal fun sent(plain: Long, kept: Long, system: String, same: List<Int>, turns: List<ChatTurn>?): Long {
        val cut = same.filter { it in 1..system.length }.maxOrNull()
        if (turns == null || cut == null || kept <= 0) return plain + kept
        val rest = system.length - cut + turns.sumOf { it.text.length }
        return if (plain.toDouble() / kept > rest.toDouble() / cut + 0.5) maxOf(plain, kept) else plain + kept
    }

    /** [system] cut at the lengths in [same]; Claude keeps everything up to each of those cuts for five minutes. */
    private fun blocks(system: String, same: List<Int>): List<TextBlockParam> {
        val cuts = same.filter { it in 1..system.length }.distinct().sorted().takeLast(4)
        return (listOf(0) + cuts).zip(cuts + system.length).filter { (a, b) -> b > a }.map { (a, b) ->
            TextBlockParam.builder().text(system.substring(a, b)).apply { if (b in cuts) cacheControl(CacheControlEphemeral.builder().build()) }.build()
        }
    }

    private fun ToolSpec.toSdk(): Tool {
        val props = Tool.InputSchema.Properties.builder()
        val properties = schema["properties"] as? JsonObject ?: JsonObject(emptyMap())
        properties.forEach { (k, v) -> props.putAdditionalProperty(k, JsonValue.from(toPlain(v))) }
        val required = (schema["required"] as? kotlinx.serialization.json.JsonArray)?.map { it.toString().trim('"') }.orEmpty()
        return Tool.builder()
            .name(name)
            .description(description)
            .inputSchema(Tool.InputSchema.builder().properties(props.build()).required(required).build())
            .build()
    }

    private fun toPlain(e: JsonElement): Any? = Json.decodeFromJsonElement(AnySerializer, e)

    companion object {
        /** Other models think always, or refuse to be told not to. */
        internal fun canSkipThinking(model: String) = "claude-haiku-5-5" in model
    }
}
