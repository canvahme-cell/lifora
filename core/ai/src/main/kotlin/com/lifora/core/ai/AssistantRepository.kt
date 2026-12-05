package com.lifora.core.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifora.core.common.Ids
import com.lifora.core.database.dao.ChatDao
import com.lifora.core.database.entity.ChatMessageEntity
import com.lifora.core.database.entity.ChatThreadEntity
import com.lifora.core.security.FileCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

private val Context.aiPrefs: DataStore<Preferences> by preferencesDataStore(name = "ai_prefs")

data class AiSettings(
    val provider: AiProvider = AiProvider.CLAUDE,
    val models: Map<AiProvider, String> = emptyMap(),
    val keySet: Set<AiProvider> = emptySet(),
    /** This month's usage per provider: tokens in / out and the estimated cost in USD (Claude only). */
    val monthIn: Long = 0,
    val monthOut: Long = 0,
    val monthUsd: Double = 0.0,
) {
    fun model(p: AiProvider = provider): String = models[p]?.takeIf { it.isNotBlank() } ?: p.defaultModel
    val ready: Boolean get() = provider in keySet && model().isNotBlank()
}

data class ChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val model: String,
    val tokensIn: Long,
    val tokensOut: Long,
    val error: Boolean,
    val at: Long,
)

data class ChatThread(val id: String, val title: String, val updatedAt: Long)

/** Keys (encrypted with a phone-bound key), model choices, usage, conversations, and the ask loop. */
@Singleton
class AssistantRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cipher: FileCipher,
    private val dao: ChatDao,
    private val tools: AssistantTools,
    private val claude: ClaudeProvider,
    private val openAi: OpenAiProvider,
    private val gemini: GeminiProvider,
    private val openRouter: OpenRouterProvider,
) {
    private val prefs get() = context.aiPrefs

    private fun monthKey(): String = LocalDate.now().let { "${it.year}${it.monthValue.toString().padStart(2, '0')}" }

    val settings: Flow<AiSettings> = prefs.data.map { p ->
        val m = monthKey()
        AiSettings(
            provider = AiProvider.entries.firstOrNull { it.name == p[PROVIDER] } ?: AiProvider.CLAUDE,
            models = AiProvider.entries.associateWith { p[stringPreferencesKey("model_${it.name}")].orEmpty() },
            keySet = AiProvider.entries.filter { p[stringPreferencesKey("key_${it.name}")] != null }.toSet(),
            monthIn = p[longPreferencesKey("in_$m")] ?: 0,
            monthOut = p[longPreferencesKey("out_$m")] ?: 0,
            monthUsd = (p[longPreferencesKey("usd_micro_$m")] ?: 0) / 1_000_000.0,
        )
    }

    suspend fun setProvider(p: AiProvider) { prefs.edit { it[PROVIDER] = p.name } }
    suspend fun setModel(p: AiProvider, model: String) { prefs.edit { it[stringPreferencesKey("model_${p.name}")] = model.trim() } }

    /** The key is encrypted with a key kept in Android Keystore before it is stored; it never leaves the phone except to its provider. */
    suspend fun setKey(p: AiProvider, key: String?) {
        prefs.edit {
            val k = stringPreferencesKey("key_${p.name}")
            if (key.isNullOrBlank()) it.remove(k) else it[k] = Base64.getEncoder().encodeToString(cipher.encrypt(key.trim().toByteArray(), "ai_key_${p.name}"))
        }
    }

    private suspend fun key(p: AiProvider): String? = prefs.data.first()[stringPreferencesKey("key_${p.name}")]?.let {
        runCatching { String(cipher.decrypt(Base64.getDecoder().decode(it), "ai_key_${p.name}")) }.getOrNull()
    }

    private fun provider(p: AiProvider): ChatProvider = when (p) {
        AiProvider.CLAUDE -> claude
        AiProvider.OPENAI -> openAi
        AiProvider.GEMINI -> gemini
        AiProvider.OPENROUTER -> openRouter
    }

    val threads: Flow<List<ChatThread>> = dao.observeThreads().map { l -> l.map { ChatThread(it.id, it.title, it.updatedAt) } }

    fun messages(threadId: String): Flow<List<ChatMessage>> = dao.observeMessages(threadId).map { l ->
        l.map { ChatMessage(it.id, it.role, it.text, it.model, it.tokensIn, it.tokensOut, it.error, it.at) }
    }

    suspend fun deleteThread(id: String) {
        dao.deleteMessages(id)
        dao.deleteThread(id)
    }

    /**
     * Saves the question, asks the chosen provider (it may call the local read-only tools), saves the answer and
     * returns the thread id. Errors are saved as an error message the UI can show.
     */
    suspend fun ask(threadId: String?, question: String): String {
        val now = System.currentTimeMillis()
        val id = threadId ?: Ids.newId(now)
        val existing = dao.getThread(id)
        dao.upsertThread(ChatThreadEntity(id, existing?.title ?: question.take(60), existing?.createdAt ?: now, now))
        val history = dao.messages(id).filter { !it.error }.takeLast(20).map { ChatTurn(it.role, it.text) }
        dao.insertMessage(ChatMessageEntity(Ids.newId(now), id, "user", question, at = now))
        val s = settings.first()
        val p = s.provider
        val model = s.model(p)
        val result = runCatching {
            val apiKey = key(p) ?: throw AiException(AiException.Kind.NO_KEY, "")
            if (model.isBlank()) throw AiException(AiException.Kind.BAD_MODEL, "")
            provider(p).chat(model, apiKey, systemPrompt(), history + ChatTurn("user", question), tools.specs, tools)
        }
        val at = System.currentTimeMillis()
        result.onSuccess { r ->
            recordUsage(model, r.inputTokens, r.outputTokens)
            val text = when {
                r.refused -> REFUSED
                r.text.isBlank() -> EMPTY
                else -> r.text
            }
            dao.insertMessage(ChatMessageEntity(Ids.newId(at), id, "assistant", text, p.name, model, r.inputTokens, r.outputTokens, error = r.refused || r.text.isBlank(), at = at))
        }.onFailure { e ->
            val kind = (e as? AiException)?.kind?.name ?: AiException.Kind.NETWORK.name
            dao.insertMessage(ChatMessageEntity(Ids.newId(at), id, "assistant", "$ERROR_PREFIX$kind", p.name, model, error = true, at = at))
        }
        dao.upsertThread(ChatThreadEntity(id, existing?.title ?: question.take(60), existing?.createdAt ?: now, at))
        return id
    }

    /** One question without tools or history (used to sort the Inbox). Throws AiException when not set up. */
    suspend fun complete(system: String, prompt: String): String {
        val s = settings.first()
        val p = s.provider
        val model = s.model(p)
        val apiKey = key(p) ?: throw AiException(AiException.Kind.NO_KEY, "")
        if (model.isBlank()) throw AiException(AiException.Kind.BAD_MODEL, "")
        val r = provider(p).chat(model, apiKey, system, listOf(ChatTurn("user", prompt)), emptyList(), ToolExecutor { _, _ -> "" }, 1)
        recordUsage(model, r.inputTokens, r.outputTokens)
        if (r.refused) throw AiException(AiException.Kind.SERVER, "refused")
        return r.text
    }

    /** True when a provider key is saved, so photo features can use AI. */
    suspend fun ready(): Boolean = settings.first().ready

    /** One question about a photo. Throws AiException when not set up. */
    suspend fun vision(system: String, prompt: String, jpeg: ByteArray): String {
        val s = settings.first()
        val p = s.provider
        val model = s.model(p)
        val apiKey = key(p) ?: throw AiException(AiException.Kind.NO_KEY, "")
        val r = provider(p).vision(model, apiKey, system, prompt, jpeg)
        recordUsage(model, r.inputTokens, r.outputTokens)
        if (r.refused) throw AiException(AiException.Kind.SERVER, "refused")
        return r.text
    }

    private suspend fun recordUsage(model: String, input: Long, output: Long) {
        val m = monthKey()
        val usd = AiPrices.estimateUsd(model, input, output) ?: 0.0
        prefs.edit {
            it[longPreferencesKey("in_$m")] = (it[longPreferencesKey("in_$m")] ?: 0) + input
            it[longPreferencesKey("out_$m")] = (it[longPreferencesKey("out_$m")] ?: 0) + output
            it[longPreferencesKey("usd_micro_$m")] = (it[longPreferencesKey("usd_micro_$m")] ?: 0) + (usd * 1_000_000).toLong()
        }
    }

    private fun systemPrompt(): String {
        val today = LocalDate.now(ZoneId.systemDefault())
        return """
            You are the assistant inside Lifora, the user's personal life and money app in Bangladesh. Today is $today (${today.dayOfWeek}).
            Answer in the language the user writes in (Bangla or English). Money is in BDT (৳) unless stated.
            Use the tools to look at the user's own data before answering questions about it; never guess numbers.
            When an answer uses an item from a tool result, cite it right after the fact with its marker exactly as given, for example [[txn:0193…]].
            Keep answers short and practical. You can only read data: if the user asks you to add or change something, tell them which screen to use.
            Do not give medical, legal or investment advice beyond general information; suggest a professional when it matters.
        """.trimIndent()
    }

    companion object {
        private val PROVIDER = stringPreferencesKey("provider")
        const val ERROR_PREFIX = "error:"
        const val REFUSED = "error:REFUSED"
        const val EMPTY = "error:EMPTY"
        val CITATION = Regex("\\[\\[(record|txn|due|person|inbox_item):([^\\]\\s]+)]]")
    }
}
