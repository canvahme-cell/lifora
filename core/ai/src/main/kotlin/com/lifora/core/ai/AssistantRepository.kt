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
    val setup: AiSetup = AiSetup(),
    /** Connections that have a key saved. */
    val keySet: Set<String> = emptySet(),
    /** This month's usage: tokens in / out and the estimated cost in USD (Claude prices only). */
    val monthIn: Long = 0,
    val monthOut: Long = 0,
    val monthUsd: Double = 0.0,
    val connectionUsd: Map<String, Double> = emptyMap(),
) {
    val ready: Boolean get() = setup.connections.any { it.id in keySet }
}

/** Result of a connection test. */
data class TestResult(val ok: Boolean, val ms: Long, val tokensIn: Long, val tokensOut: Long, val error: String?)

/** Which connection and model answered, for the "answered by" line. */
data class Routed(val result: ChatResult, val connection: AiConnection, val model: String)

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
    private val usage: com.lifora.core.database.dao.AiUsageDao,
    private val tools: AssistantTools,
    private val claude: ClaudeProvider,
    private val openAi: OpenAiProvider,
    private val gemini: GeminiProvider,
    private val openRouter: OpenRouterProvider,
) {
    private val prefs get() = context.aiPrefs

    private fun monthKey(): String = LocalDate.now().let { "${it.year}${it.monthValue.toString().padStart(2, '0')}" }

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    val settings: Flow<AiSettings> = prefs.data.map { p ->
        val m = monthKey()
        val setup = p[SETUP]?.let { runCatching { json.decodeFromString(AiSetup.serializer(), it) }.getOrNull() } ?: AiSetup()
        AiSettings(
            setup = setup,
            keySet = setup.connections.filter { p[ckey(it.id)] != null }.map { it.id }.toSet(),
            monthIn = p[longPreferencesKey("in_$m")] ?: 0,
            monthOut = p[longPreferencesKey("out_$m")] ?: 0,
            monthUsd = (p[longPreferencesKey("usd_micro_$m")] ?: 0) / 1_000_000.0,
            connectionUsd = setup.connections.associate { it.id to (p[longPreferencesKey("usd_micro_${it.id}_$m")] ?: 0) / 1_000_000.0 },
        )
    }

    private fun ckey(id: String) = stringPreferencesKey("ckey_$id")

    /** Moves the one-key-per-company settings of 0.9 and earlier into connections (once). */
    private suspend fun migrate() {
        val p = prefs.data.first()
        if (p[SETUP] != null) return
        val conns = ArrayList<AiConnection>()
        val keys = HashMap<String, String>()
        AiProvider.entries.forEach { prov ->
            val stored = p[stringPreferencesKey("key_${prov.name}")] ?: return@forEach
            val key = runCatching { String(cipher.decrypt(Base64.getDecoder().decode(stored), "ai_key_${prov.name}")) }.getOrNull() ?: return@forEach
            val model = p[stringPreferencesKey("model_${prov.name}")]?.takeIf { it.isNotBlank() } ?: prov.defaultModel
            val id = prov.name.lowercase()
            conns += AiConnection(id, label(prov), prov, models = listOfNotNull(model.takeIf { it.isNotBlank() }))
            keys[id] = key
        }
        val chosen = AiProvider.entries.firstOrNull { it.name == p[PROVIDER] }?.name?.lowercase()
        val ordered = conns.sortedBy { if (it.id == chosen) 0 else 1 }
        val routes = AiTask.entries.associateWith { ordered.mapNotNull { c -> c.models.firstOrNull()?.let { RouteStep(c.id, it) } } }
        saveSetup(AiSetup(conns, routes))
        keys.forEach { (id, k) -> storeKey(id, k) }
    }

    private suspend fun setup(): AiSetup {
        migrate()
        return settings.first().setup
    }

    private suspend fun saveSetup(s: AiSetup) = prefs.edit { it[SETUP] = json.encodeToString(AiSetup.serializer(), s) }

    private suspend fun storeKey(id: String, key: String?) = prefs.edit {
        if (key.isNullOrBlank()) it.remove(ckey(id)) else it[ckey(id)] = Base64.getEncoder().encodeToString(cipher.encrypt(key.trim().toByteArray(), "ai_ckey_$id"))
    }

    private suspend fun key(id: String): String? = prefs.data.first()[ckey(id)]?.let {
        runCatching { String(cipher.decrypt(Base64.getDecoder().decode(it), "ai_ckey_$id")) }.getOrNull()
    }

    /** Moves old settings into connections (call when the settings screen opens). */
    suspend fun prepare() = migrate()

    /**
     * Adds or updates a connection. A new key is stored encrypted, then the model list is read from the provider.
     * Returns the number of models found, or -1 when the list could not be read (the connection is still saved).
     */
    suspend fun saveConnection(c: AiConnection, key: String?): Int {
        val s = setup()
        if (!key.isNullOrBlank()) storeKey(c.id, key)
        val models = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ModelCatalog.fetch(c, key(c.id) ?: "") } }.getOrNull()
        val saved = c.copy(models = models?.takeIf { it.isNotEmpty() } ?: c.models)
        val isNew = s.connection(c.id) == null
        val conns = if (isNew) s.connections + saved else s.connections.map { if (it.id == c.id) saved else it }
        // A new connection joins the end of each task's list with its suggested model.
        val routes = if (!isNew) s.routes else AiTask.entries.associateWith { t ->
            s.route(t) + listOfNotNull(ModelCatalog.suggest(saved, t)?.let { RouteStep(saved.id, it) })
        }
        saveSetup(AiSetup(conns, routes))
        return models?.size ?: -1
    }

    suspend fun deleteConnection(id: String) {
        val s = setup()
        saveSetup(AiSetup(s.connections.filter { it.id != id }, s.routes.mapValues { (_, l) -> l.filter { it.connectionId != id } }))
        storeKey(id, null)
    }

    suspend fun setRoute(task: AiTask, steps: List<RouteStep>) {
        val s = setup()
        saveSetup(s.copy(routes = s.routes + (task to steps)))
    }

    /**
     * A tiny request through one connection and model, to check the key, address and model. For writing down speech
     * ([task] TRANSCRIBE, or a model made only for that) it is a second of silence: those models refuse plain text.
     */
    suspend fun test(connectionId: String, model: String, task: AiTask? = null): TestResult {
        val speech = task == AiTask.TRANSCRIBE || (task == null && "transcribe" in model)
        val c = setup().connection(connectionId) ?: return TestResult(false, 0, 0, 0, AiException.Kind.NO_KEY.name)
        val k = key(c.id) ?: return TestResult(false, 0, 0, 0, AiException.Kind.NO_KEY.name)
        val start = System.currentTimeMillis()
        return try {
            val r = if (speech) providerFor(c).transcribe(model, k, SilentClip.bytes, SilentClip.MIME, "Bangla") else providerFor(c).chat(model, k, "Reply with the single word OK.", listOf(ChatTurn("user", "ping")), emptyList(), ToolExecutor { _, _ -> "" }, 1, true)
            val ms = System.currentTimeMillis() - start
            log("TEST", c, model, r, ms, null, 1)
            // Nobody speaks in the silent clip, so no words is the right answer there.
            val ok = speech || r.text.isNotBlank()
            TestResult(ok, ms, r.inputTokens, r.outputTokens, if (ok) null else "EMPTY")
        } catch (e: AiException) {
            val ms = System.currentTimeMillis() - start
            log("TEST", c, model, null, ms, e.kind.name, 1)
            TestResult(false, ms, 0, 0, e.kind.name)
        }
    }

    /** Saves one request in the usage history (this phone only) and the month's totals. */
    private suspend fun log(task: String, c: AiConnection, model: String, r: ChatResult?, ms: Long, error: String?, attempt: Int) {
        val now = System.currentTimeMillis()
        val usd = r?.let { AiPrices.estimateUsd(model, it.inputTokens, it.outputTokens) } ?: 0.0
        runCatching {
            usage.insert(
                com.lifora.core.database.entity.AiUsageEntity(
                    id = Ids.newId(now), at = now, task = task, connectionId = c.id, connectionName = c.name, model = model,
                    tokensIn = r?.inputTokens ?: 0, tokensOut = r?.outputTokens ?: 0, usdMicro = (usd * 1_000_000).toLong(),
                    durationMs = ms, ok = error == null, error = error.orEmpty(), attempt = attempt,
                ),
            )
            if (now % 50 == 0L) usage.prune(5000)
        }
        if (r != null) recordUsage(c.id, model, r.inputTokens, r.outputTokens)
    }

    fun recentUsage(limit: Int = 300): Flow<List<com.lifora.core.database.entity.AiUsageEntity>> = usage.observeRecent(limit)
    fun usageFor(connectionId: String, limit: Int = 100): Flow<List<com.lifora.core.database.entity.AiUsageEntity>> = usage.observeFor(connectionId, limit)
    fun totalsByConnection(since: Long = 0): Flow<List<com.lifora.core.database.entity.AiUsageTotals>> = usage.observeByConnection(since)
    fun tasksFor(connectionId: String) = usage.observeTasksFor(connectionId)
    fun modelsFor(connectionId: String) = usage.observeModelsFor(connectionId)

    /** Last 30 days per model for [task], for the suggested order. */
    fun stepStats(task: AiTask): Flow<List<StepStats>> =
        usage.observeSteps(task.name, System.currentTimeMillis() - 30L * 86_400_000).map { l ->
            l.map { StepStats(it.connectionId, it.model, it.requests, it.okCount, it.usdMicro, it.durationMs) }
        }
    fun total(since: Long = 0) = usage.observeTotal(since)

    private val claudeByBase = HashMap<String, ClaudeProvider>()

    private fun providerFor(c: AiConnection): ChatProvider = when (c.provider) {
        AiProvider.CLAUDE -> AiEndpoints.claudeBase(c.baseUrl)?.let { base -> synchronized(claudeByBase) { claudeByBase.getOrPut(base) { ClaudeProvider().apply { baseUrl = base } } } } ?: claude
        AiProvider.OPENAI -> if (c.baseUrl.isBlank()) openAi else OpenAiCompatibleProvider(AiEndpoints.openAiChat(c.baseUrl, ""))
        AiProvider.OPENROUTER -> if (c.baseUrl.isBlank()) openRouter else OpenRouterProvider(AiEndpoints.openAiChat(c.baseUrl, ""))
        AiProvider.GEMINI -> gemini
    }

    /** Steps resting after a failure, until the time given. */
    private val resting = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Tries the task's models in order. A busy, failing or over-budget step is skipped (and rests for a while), so the
     * work goes on with the next one. Throws the last error when none could answer.
     */
    internal suspend fun route(task: AiTask, blankOk: Boolean = false, call: suspend (ChatProvider, String, String) -> ChatResult): Routed {
        val s = setup()
        val usd = settings.first().connectionUsd
        val now = System.currentTimeMillis()
        val steps = (if (task == AiTask.TRANSCRIBE) s.speechSteps() else s.route(task)).mapNotNull { st -> s.connection(st.connectionId)?.let { it to st.model } }
            .filter { (c, _) -> c.monthlyCapUsd <= 0 || (usd[c.id] ?: 0.0) < c.monthlyCapUsd }
        if (steps.isEmpty()) throw AiException(AiException.Kind.NO_KEY, "")
        // Resting steps go last instead of being dropped: better a retry than no answer.
        val ordered = steps.sortedBy { (c, m) -> if ((resting["${c.id}|$m"] ?: 0) > now) 1 else 0 }
        var last: AiException? = null
        var attempt = 0
        for ((c, model) in ordered) {
            val k = key(c.id) ?: continue
            attempt++
            val start = System.currentTimeMillis()
            try {
                val r = call(providerFor(c), model, k)
                val bad = r.refused || (r.text.isBlank() && !blankOk)
                log(task.name, c, model, r, System.currentTimeMillis() - start, if (bad) (if (r.refused) "REFUSED" else "EMPTY") else null, attempt)
                if (bad) {
                    last = AiException(AiException.Kind.SERVER, "refused or empty")
                    continue
                }
                resting.remove("${c.id}|$model")
                return Routed(r, c, model)
            } catch (e: AiException) {
                last = e
                log(task.name, c, model, null, System.currentTimeMillis() - start, e.kind.name, attempt)
                val pause = when (e.kind) {
                    AiException.Kind.RATE_LIMIT -> 60_000L
                    AiException.Kind.BAD_KEY, AiException.Kind.BAD_MODEL -> 30 * 60_000L
                    else -> 20_000L
                }
                resting["${c.id}|$model"] = System.currentTimeMillis() + pause
            }
        }
        throw last ?: AiException(AiException.Kind.NO_KEY, "")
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
        // A password said in the chat is neither sent nor kept: only the reminder to use the Vault is.
        if (com.lifora.core.model.smart.SecretDetect.detect(question) != null) {
            dao.upsertThread(ChatThreadEntity(id, existing?.title ?: "🔒", existing?.createdAt ?: now, now))
            dao.insertMessage(ChatMessageEntity(Ids.newId(now), id, "user", "🔒 •••", error = true, at = now))
            dao.insertMessage(ChatMessageEntity(Ids.newId(now + 1), id, "assistant", SECRET, "", "", error = true, at = now + 1))
            return id
        }
        dao.upsertThread(ChatThreadEntity(id, existing?.title ?: question.take(60), existing?.createdAt ?: now, now))
        val history = dao.messages(id).filter { !it.error }.takeLast(20).map { ChatTurn(it.role, it.text) }
        dao.insertMessage(ChatMessageEntity(Ids.newId(now), id, "user", question, at = now))
        val result = runCatching {
            route(AiTask.ASSISTANT) { prov, model, k -> prov.chat(model, k, systemPrompt(), history + ChatTurn("user", question), tools.specs, tools) }
        }
        val at = System.currentTimeMillis()
        result.onSuccess { routed ->
            val r = routed.result
            val text = when {
                r.refused -> REFUSED
                r.text.isBlank() -> EMPTY
                else -> r.text
            }
            dao.insertMessage(ChatMessageEntity(Ids.newId(at), id, "assistant", text, routed.connection.name, routed.model, r.inputTokens, r.outputTokens, error = r.refused || r.text.isBlank(), at = at))
        }.onFailure { e ->
            val kind = (e as? AiException)?.kind?.name ?: AiException.Kind.NETWORK.name
            dao.insertMessage(ChatMessageEntity(Ids.newId(at), id, "assistant", "$ERROR_PREFIX$kind", "", "", error = true, at = at))
        }
        dao.upsertThread(ChatThreadEntity(id, existing?.title ?: question.take(60), existing?.createdAt ?: now, at))
        return id
    }

    /** One question without tools or history (used to sort the Inbox), at low effort unless [careful]. Throws AiException when not set up. */
    suspend fun complete(system: String, prompt: String, task: AiTask = AiTask.INBOX, careful: Boolean = false): String =
        route(task) { prov, model, k -> prov.chat(model, k, system, listOf(ChatTurn("user", prompt)), emptyList(), ToolExecutor { _, _ -> "" }, 1, !careful) }.result.text

    /** True when the photo route has a connection with a key, so photo features can use AI. */
    suspend fun ready(): Boolean = setup().route(AiTask.VISION).isNotEmpty() && settings.first().ready

    /** One question about a photo. Throws AiException when not set up. */
    suspend fun vision(system: String, prompt: String, jpeg: ByteArray): String =
        route(AiTask.VISION) { prov, model, k -> prov.vision(model, k, system, prompt, jpeg) }.result.text

    /** An account that can write down speech is set up with a key. */
    val hears: Flow<Boolean> = settings.map { s -> s.setup.speechSteps().any { it.connectionId in s.keySet } }

    /**
     * Writes down recorded speech with the models of the Voice list; empty when nobody spoke. [language] is what the
     * speaker mostly uses, e.g. "Bangla". Neither the audio nor the words are kept. Throws AiException.
     */
    suspend fun transcribe(audio: ByteArray, mimeType: String, language: String, names: List<String> = emptyList()): String =
        route(AiTask.TRANSCRIBE, blankOk = true) { prov, model, k -> prov.transcribe(model, k, audio, mimeType, language, names) }.result.text

    private suspend fun recordUsage(connectionId: String, model: String, input: Long, output: Long) {
        val m = monthKey()
        val usd = AiPrices.estimateUsd(model, input, output) ?: 0.0
        var spent = 0L
        prefs.edit {
            val ck = longPreferencesKey("usd_micro_${connectionId}_$m")
            it[ck] = (it[ck] ?: 0) + (usd * 1_000_000).toLong()
            spent = it[ck] ?: 0
            it[longPreferencesKey("in_$m")] = (it[longPreferencesKey("in_$m")] ?: 0) + input
            it[longPreferencesKey("out_$m")] = (it[longPreferencesKey("out_$m")] ?: 0) + output
            it[longPreferencesKey("usd_micro_$m")] = (it[longPreferencesKey("usd_micro_$m")] ?: 0) + (usd * 1_000_000).toLong()
        }
        budgetAlert(connectionId, spent / 1_000_000.0, m)
    }

    /** Tells the user once a month when a connection reaches 80% of its monthly limit, and again at 100%. */
    private suspend fun budgetAlert(connectionId: String, spentUsd: Double, month: String) {
        val c = setup().connection(connectionId) ?: return
        if (c.monthlyCapUsd <= 0) return
        val level = when {
            spentUsd >= c.monthlyCapUsd -> 100
            spentUsd >= c.monthlyCapUsd * 0.8 -> 80
            else -> return
        }
        val key = longPreferencesKey("cap_alert_${connectionId}_$month")
        if ((prefs.data.first()[key] ?: 0) >= level) return
        val text = context.getString(
            if (level == 100) com.lifora.core.data.R.string.nt_ai_cap_full else com.lifora.core.data.R.string.nt_ai_cap_80,
            c.name, String.format(java.util.Locale.US, "%.2f", spentUsd), String.format(java.util.Locale.US, "%.2f", c.monthlyCapUsd),
        )
        val t = com.lifora.core.data.notify.NotifyType.AI_BUDGET
        val shown = com.lifora.core.data.notify.NotificationCenter.post(
            context, t, 4300 + (connectionId.hashCode() and 0xff),
            com.lifora.core.data.notify.NotificationCenter.builder(context, t).setContentTitle(context.getString(com.lifora.core.data.R.string.nt_ai_cap_title)).setContentText(text)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text)),
        )
        if (shown) prefs.edit { it[key] = level.toLong() }
    }

    private fun systemPrompt(): String {
        val today = LocalDate.now(ZoneId.systemDefault())
        return """
            You are the assistant inside Lifora, the user's personal life and money app in Bangladesh. Today is $today (${today.dayOfWeek}).
            Answer in the language the user writes in (Bangla or English). Money is in BDT (৳) unless stated.
            Use the tools to look at the user's own data before answering questions about it; never guess numbers.
            When an answer uses an item from a tool result, cite it right after the fact with its marker exactly as given, for example [[txn:0193…]].
            Keep answers short and practical. To add something (an expense, income, task, reminder, note, idea, things to buy, money lent or borrowed) call propose_entry once per entry (to make the phone lock itself, propose_phone_lock):
            the user confirms each card, so say "tap Add to save", never that it is saved. You cannot change or delete existing items: tell them which screen to use.
            Do not give medical, legal or investment advice beyond general information; suggest a professional when it matters.
        """.trimIndent()
    }

    companion object {
        private val PROVIDER = stringPreferencesKey("provider")
        private val SETUP = stringPreferencesKey("setup_v2")

        fun label(p: AiProvider): String = when (p) {
            AiProvider.CLAUDE -> "Claude"
            AiProvider.OPENAI -> "OpenAI"
            AiProvider.GEMINI -> "Gemini"
            AiProvider.OPENROUTER -> "OpenRouter"
        }
        const val ERROR_PREFIX = "error:"
        const val REFUSED = "error:REFUSED"
        const val EMPTY = "error:EMPTY"
        const val SECRET = "error:SECRET"
        val CITATION = Regex("\\[\\[(record|txn|due|person|inbox_item):([^\\]\\s]+)]]")
    }
}
