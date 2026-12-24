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
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.StopReason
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
    ): ChatResult = withContext(Dispatchers.IO) {
        val client = client(apiKey)
        val messages = ArrayList<MessageParam>()
        history.forEach { t ->
            messages += if (t.role == "user") MessageParam.ofUser(t.text) else MessageParam.ofAssistant(t.text)
        }
        val sdkTools = tools.map { it.toSdk() }
        var inTokens = 0L
        var outTokens = 0L
        var calls = 0
        repeat(maxSteps) {
            val params = MessageCreateParams.builder()
                .model(model)
                .maxTokens(16000L)
                .system(system)
                .messages(messages)
                .apply { if (sdkTools.isNotEmpty()) tools(sdkTools.map { com.anthropic.models.messages.ToolUnion.ofTool(it) }) }
                .outputConfig(OutputConfig.builder().effort(if (lowEffort) OutputConfig.Effort.LOW else OutputConfig.Effort.MEDIUM).build())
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
            inTokens += response.usage().inputTokens()
            outTokens += response.usage().outputTokens()
            val stop = response.stopReason().orElse(null)
            if (stop == StopReason.REFUSAL) return@withContext ChatResult("", inTokens, outTokens, calls, refused = true)
            val toolUses = response.content().mapNotNull { it.toolUse().orElse(null) }
            if (stop != StopReason.TOOL_USE || toolUses.isEmpty()) {
                val text = response.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("\n").trim()
                // Some third-party services report their limit as an ordinary answer that cost nothing. It is not one.
                if (text.isNotEmpty() && response.usage().outputTokens() == 0L) throw AiException(AiException.Kind.RATE_LIMIT, text.take(200))
                return@withContext ChatResult(text, inTokens, outTokens, calls)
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
        ChatResult("", inTokens, outTokens, calls)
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
}
