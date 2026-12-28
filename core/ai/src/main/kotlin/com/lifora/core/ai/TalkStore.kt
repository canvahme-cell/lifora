package com.lifora.core.ai

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.lifora.core.common.ApplicationScope
import com.lifora.core.common.Ids
import com.lifora.core.database.dao.ChatDao
import com.lifora.core.database.entity.ChatMessageEntity
import com.lifora.core.database.entity.ChatThreadEntity
import com.lifora.core.model.smart.AiAction
import com.lifora.core.model.smart.AiChange
import com.lifora.core.model.smart.AiFact
import com.lifora.core.model.smart.AiReading
import com.lifora.core.model.smart.SecretDetect
import com.lifora.core.model.smart.SmartKind
import com.lifora.core.model.smart.SmartProposal
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Something of the user's that an answer is about. [label] is how it was called then. */
@Serializable
data class Found(val type: String, val id: String, val label: String = "")

/** A change to a found item that waits for the user's yes. */
@Serializable
data class Change(val item: Found, val act: AiChange.Act, val date: String? = null, val time: String? = null)

/** The card of an answer: figures and items the phone found, and what could be asked next. */
@Serializable
data class Shown(val title: String = "", val facts: List<AiFact> = emptyList(), val items: List<Found> = emptyList(), val next: List<String> = emptyList())

/** One line of a talk as it is kept. */
@Serializable
data class KeptLine(
    val shown: Shown? = null,
    /** Something that happened in the talk, and what it was about. */
    val event: TalkEvent? = null,
    val items: List<String> = emptyList(),
)

enum class TalkEvent { SAVED, REMEMBERED, FORGOT, CHANGED, SKILL, VAULT, /** What was saved was taken back. */ UNDONE }

data class TalkMessage(val mine: Boolean, val text: String, val at: Long, val kept: KeptLine = KeptLine(), /** About a login: only that it was so is kept. */ val private: Boolean = false)

/** A line as the AI reads it: what was said, what the card said, and what was done. */
internal fun TalkMessage.forAi() = Understanding.Talk.Line(
    mine,
    listOf(
        text, kept.shown?.let { s -> (listOf(s.title) + s.facts.map { "${it.label}: ${it.value}" } + s.items.take(6).map { it.label }).filter { it.isNotBlank() }.joinToString("; ").let { if (it.isEmpty()) "" else "[card: $it]" } }.orEmpty(),
        kept.event?.let { "(${it.name.lowercase()}: ${kept.items.joinToString("; ")})" }.orEmpty(),
    ).filter { it.isNotBlank() }.joinToString(" "),
    at,
)

data class TalkThread(val id: String, val title: String, val at: Long, val pinned: Boolean)

/** A talk brought back: what was said, and the cards that were not saved. */
data class KeptTalk(val id: String, val lines: List<TalkMessage>, val cards: List<SmartProposal>)

/** The talks with Lifora, kept on this phone in the encrypted database. Never a login, and never what was said about one. */
@Singleton
class TalkStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ChatDao,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    /** One write after another, so that the newest state is the one that stays. */
    private val writing = Mutex()
    private val gone = java.util.Collections.synchronizedSet(HashSet<String>())

    val threads: Flow<List<TalkThread>> = dao.observeThreads().map { l -> l.map { it.toThread() } }
    fun search(words: String): Flow<List<TalkThread>> = if (words.isBlank()) threads else dao.search(words.trim()).map { l -> l.map { it.toThread() } }
    private fun ChatThreadEntity.toThread() = TalkThread(id, title, updatedAt, pinned)

    /** Days a talk is kept after its last word; 0 = always. */
    val keepDays: Flow<Int> = context.agentPrefs.data.map { it[KEEP] ?: 90 }
    suspend fun setKeepDays(days: Int) {
        context.agentPrefs.edit { it[KEEP] = days }
        prune()
    }

    /** Lets talks go that are older than the user keeps them. */
    suspend fun prune(now: Long = System.currentTimeMillis()) {
        val days = keepDays.first()
        if (days > 0) writing.withLock { dao.prune(now - days * 86_400_000L) }
    }

    /** Keeps the talk [id] as it is now. */
    fun keep(id: String, lines: List<TalkMessage>, cards: List<SmartProposal>) {
        if (lines.isEmpty() || id in gone) return
        val rows = ArrayList<ChatMessageEntity>()
        var last = 0L
        lines.forEach { l ->
            val at = maxOf(l.at, last + 1).also { last = it }
            val row = "$id-${rows.size.toString().padStart(4, '0')}"
            if (!l.private) rows += ChatMessageEntity(row, id, if (l.mine) "user" else "assistant", SecretDetect.veil(l.text), at = at, data = json.encodeToString(KeptLine.serializer(), l.kept).takeIf { it != "{}" }.orEmpty())
            // What was said about a login becomes one line that says no more than that.
            else if (rows.lastOrNull()?.data != VAULT) rows += ChatMessageEntity(row, id, "assistant", "", at = at, data = VAULT)
        }
        val open = cards.mapIndexedNotNull { i, p -> if (p.kind == SmartKind.SECRET || p.secret != null) null else AiReading.write(AiReading.of(p, i + 1)) }
        val title = lines.firstOrNull { it.mine && !it.private }?.text?.replace('\n', ' ')?.trim()?.take(80).orEmpty()
        scope.launch {
            writing.withLock {
                if (id in gone) return@withLock
                val had = dao.getThread(id)
                dao.replace(ChatThreadEntity(id, SecretDetect.veil(title), had?.createdAt ?: rows.first().at, last, pinned = had?.pinned ?: false, cards = if (open.isEmpty()) "" else open.joinToString(",", "[", "]")), rows)
            }
        }
    }

    suspend fun open(id: String): KeptTalk? = writing.withLock {
        val t = dao.getThread(id) ?: return null
        val lines = dao.messages(id).filter { !it.error }.map { it.toMessage() }
        val cards = t.cards.takeIf { it.isNotEmpty() }?.let { runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(AiAction.serializer()), it) }.getOrNull() }.orEmpty()
        KeptTalk(id, lines, cards.map { it.toProposal() })
    }

    private fun ChatMessageEntity.toMessage(): TalkMessage {
        val kept = data.takeIf { it.isNotEmpty() }?.let { runCatching { json.decodeFromString(KeptLine.serializer(), it) }.getOrNull() } ?: KeptLine()
        // Answers of the assistant before 0.37 name their items inside the text.
        val old = MARKER.findAll(text).map { Found(it.groupValues[1], it.groupValues[2]) }.distinct().toList()
        return TalkMessage(role == "user", MARKER.replace(text, "").trim(), at, if (old.isEmpty()) kept else kept.copy(shown = Shown(items = old)))
    }

    /** What was said in the talks other than [besides] between two moments, each talk in its order. Nothing about a login is in it. */
    suspend fun past(from: Long, until: Long, besides: String): List<List<Understanding.Talk.Line>> =
        dao.between(from, until, besides, 3000).groupBy { it.threadId }.values.map { l ->
            l.asReversed().map { it.toMessage() }.filter { it.kept.event != TalkEvent.VAULT }.map { it.forAi() }.filter { it.text.isNotBlank() && "•••" !in it.text }
        }.filter { it.isNotEmpty() }

    suspend fun pin(id: String, pinned: Boolean) = writing.withLock { dao.setPinned(id, pinned) }

    /** The talk is gone; what was saved from it stays. */
    suspend fun delete(id: String) { gone += id; writing.withLock { dao.remove(id) } }

    suspend fun clear() {
        gone += dao.observeThreads().first().map { it.id }
        writing.withLock { dao.clear() }
    }

    /** What the user asked in other talks of the last month, newest first. */
    suspend fun saidBefore(besides: String): List<String> =
        dao.said(System.currentTimeMillis() - 30L * 86_400_000, besides, 200).map { it.text }.filter { it.isNotBlank() && "•••" !in it }

    companion object {
        private val KEEP = intPreferencesKey("keep_days")
        val KEEP_CHOICES = listOf(30, 90, 365, 0)
        private const val VAULT = "{\"event\":\"VAULT\"}"
        private val MARKER = Regex("\\[\\[(record|txn|due|person|inbox_item):([^\\]\\s]+)]]")
        fun newId(): String = Ids.newId(System.currentTimeMillis())
    }
}
