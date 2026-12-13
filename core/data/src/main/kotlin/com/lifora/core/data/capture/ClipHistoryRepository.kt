package com.lifora.core.data.capture

import android.content.Context
import com.lifora.core.common.ApplicationScope
import com.lifora.core.database.dao.ClipDao
import com.lifora.core.database.entity.ClipItemEntity
import com.lifora.core.model.clip.Clip
import com.lifora.core.model.clip.ClipKind
import com.lifora.core.model.clip.ClipRules
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** How the clipboard history works (kept on the phone). */
data class ClipSettings(
    val enabled: Boolean = true,
    /** AUTO: a new copy is saved when Lifora comes to the front; ASK: Lifora asks first; OFF: only what you save. */
    val capture: String = "AUTO",
    /** Days a clip not used is kept (0 = for ever). Pinned clips are always kept. */
    val keepDays: Int = 30,
    val max: Int = 500,
    val otpMinutes: Int = 10,
    val skipPasswords: Boolean = true,
    /** The "📋 Lifora clipboard" bar in the notifications. */
    val notification: Boolean = false,
    /** The clipboard keyboard goes back to your own keyboard after a clip is pasted. */
    val keyboardReturns: Boolean = true,
)

/**
 * The clipboard history: copies made in Lifora, copies found when Lifora comes to the front, and copies saved from
 * the notification, the tile, the text-selection menu and Share. Sensitive copies (passwords, the Vault) are never
 * kept, nor text that looks like a password when that is turned on; OTPs go by themselves after a few minutes. Kept
 * only on this phone.
 */
@Singleton
class ClipHistoryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ClipDao,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("clip_history", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<ClipSettings> = _settings.asStateFlow()

    val clips: Flow<List<Clip>> = dao.observeAll().map { l -> ClipRules.ordered(l.map { it.toClip() }) }
    fun recent(limit: Int): Flow<List<Clip>> = dao.observeRecent(limit).map { l -> l.map { it.toClip() } }

    private fun load(): ClipSettings {
        // Turning the old "copied text" question off meant: do not look at the clipboard.
        val old = context.getSharedPreferences("clip_offer", Context.MODE_PRIVATE)
        val defaultCapture = if (old.contains("on") && !old.getBoolean("on", true)) "OFF" else "AUTO"
        return ClipSettings(
            enabled = prefs.getBoolean("enabled", true),
            capture = prefs.getString("capture", defaultCapture) ?: defaultCapture,
            keepDays = prefs.getInt("keep_days", 30),
            max = prefs.getInt("max", 500),
            otpMinutes = prefs.getInt("otp_minutes", 10),
            skipPasswords = prefs.getBoolean("skip_passwords", true),
            notification = prefs.getBoolean("notification", false),
            keyboardReturns = prefs.getBoolean("keyboard_returns", true),
        )
    }

    fun update(block: (ClipSettings) -> ClipSettings) {
        val s = block(_settings.value)
        prefs.edit().putBoolean("enabled", s.enabled).putString("capture", s.capture).putInt("keep_days", s.keepDays).putInt("max", s.max)
            .putInt("otp_minutes", s.otpMinutes).putBoolean("skip_passwords", s.skipPasswords).putBoolean("notification", s.notification).putBoolean("keyboard_returns", s.keyboardReturns).apply()
        _settings.value = s
        refreshNote()
        scope.launch { purge() }
    }

    /**
     * Keeps [text] (or moves the same text up). Returns the clip, or null when it is not kept (history off, empty,
     * sensitive, or a password while that is turned on).
     */
    suspend fun add(text: String, source: String, sensitive: Boolean = false): Clip? {
        val s = _settings.value
        if (!s.enabled) return null
        val t = text.trim().take(ClipRules.MAX_LENGTH)
        if (!ClipRules.keep(t, sensitive, s.skipPasswords)) return null
        val now = System.currentTimeMillis()
        val hash = ClipOffer.hash(t)
        dao.byHash(hash)?.let { e ->
            dao.touch(e.id, now)
            refreshNote()
            return dao.get(e.id)?.toClip()
        }
        val kind = ClipRules.detect(t)
        val e = ClipItemEntity(
            UUID.randomUUID().toString(), t, kind.name, hash, source, createdAt = now, lastUsedAt = now,
            expiresAt = ClipRules.expiresAt(kind, now, s.otpMinutes),
        )
        dao.insert(e)
        purge()
        refreshNote()
        return e.toClip()
    }

    /** Copied again from the history: it moves to the top. */
    suspend fun used(id: String) = dao.touch(id, System.currentTimeMillis())

    suspend fun pin(id: String, pinned: Boolean) {
        dao.setPinned(id, pinned, if (pinned) dao.maxPinnedOrder() + 1 else 0)
        refreshNote()
    }

    /** The pinned clips in the order the user dragged them to. */
    suspend fun reorderPinned(ids: List<String>) {
        ids.forEachIndexed { i, id -> dao.get(id)?.let { dao.upsert(it.copy(sortOrder = i + 1)) } }
        refreshNote()
    }

    suspend fun edit(id: String, text: String, label: String) {
        val e = dao.get(id) ?: return
        val t = text.trim().take(ClipRules.MAX_LENGTH).ifEmpty { return }
        val hash = ClipOffer.hash(t)
        // Edited into a text that is already kept: the two become one.
        dao.byHash(hash)?.takeIf { it.id != id }?.let { other -> dao.delete(listOf(other.id)) }
        dao.upsert(e.copy(text = t, hash = hash, kind = ClipRules.detect(t).name, label = label.trim().take(60)))
        refreshNote()
    }

    /** Removes [ids]; returns them so "Undo" can put them back. */
    suspend fun delete(ids: List<String>): List<Clip> {
        val gone = ids.mapNotNull { dao.get(it)?.toClip() }
        dao.delete(ids)
        refreshNote()
        return gone
    }

    suspend fun restore(clips: List<Clip>) {
        dao.upsertAll(clips.map { it.toEntity() })
        refreshNote()
    }

    suspend fun deleteUnpinned() {
        dao.deleteUnpinned()
        refreshNote()
    }

    /** Removes expired, old and overflowing clips (never pinned ones). */
    suspend fun purge() {
        val s = _settings.value
        val gone = ClipRules.purge(dao.all().map { it.toClip() }, System.currentTimeMillis(), s.keepDays, s.max)
        if (gone.isNotEmpty()) dao.delete(gone.toList())
    }

    suspend fun latest(limit: Int): List<Clip> = dao.all().map { it.toClip() }.sortedByDescending { it.lastUsedAt }.take(limit)

    /** Puts the clipboard notification in step with the setting and the newest clips. */
    fun refreshNote() {
        scope.launch { runCatching { ClipNotification.show(context, _settings.value, latest(3)) } }
        // The pinned-clips widget too.
        runCatching { com.lifora.core.data.reminders.refreshTodayWidget(context) }
    }

    /** Fire-and-forget [add] for places that are not coroutines (copy buttons, activities). */
    fun addLater(text: String, source: String, sensitive: Boolean = false, then: (Clip?) -> Unit = {}) {
        scope.launch { then(runCatching { add(text, source, sensitive) }.getOrNull()) }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Access {
        fun clipHistory(): ClipHistoryRepository
    }

    companion object {
        /** The repository from code that has no injection (objects, activities without Hilt). */
        fun from(context: Context): ClipHistoryRepository =
            EntryPointAccessors.fromApplication(context.applicationContext, Access::class.java).clipHistory()
    }
}

private fun ClipItemEntity.toClip() = Clip(
    id, text, runCatching { ClipKind.valueOf(kind) }.getOrDefault(ClipKind.TEXT), hash, source, pinned, label, sortOrder, createdAt, lastUsedAt, useCount, expiresAt,
)

private fun Clip.toEntity() = ClipItemEntity(id, text, kind.name, hash, source, pinned, label, sortOrder, createdAt, lastUsedAt, useCount, expiresAt)
