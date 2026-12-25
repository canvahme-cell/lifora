package com.lifora.core.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lifora.core.common.Ids
import com.lifora.core.database.dao.AgentDao
import com.lifora.core.database.entity.AiMemoryEntity
import com.lifora.core.database.entity.AiSkillEntity
import com.lifora.core.database.entity.AiSkillVersionEntity
import com.lifora.core.model.smart.SecretDetect
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.agentPrefs: DataStore<Preferences> by preferencesDataStore(name = "ai_agent")

/** One thing the assistant remembers about the user. */
data class Memory(val id: String, val text: String, val at: Long)

/** How to do one kind of work. The AI sees [name] and [whenTo] of every skill that is on, and [how] when it picks one. */
data class Skill(
    val id: String, val name: String, val whenTo: String, val how: String,
    val builtIn: Boolean = false, val enabled: Boolean = true, val archived: Boolean = false, val uses: Int = 0, val usedAt: Long = 0, val updatedAt: Long = 0,
) {
    val active: Boolean get() = enabled && !archived
}

data class SkillVersion(val id: String, val name: String, val whenTo: String, val how: String, val at: Long)

/** What the assistant remembers and can do. All of it stays on this phone, in the encrypted database. */
@Singleton
class AgentRepository @Inject constructor(@ApplicationContext private val context: Context, private val dao: AgentDao) {
    private val prefs get() = context.agentPrefs

    // ---------------------------------------------------------------- memory

    val memories: Flow<List<Memory>> = dao.observeMemories().map { l -> l.map { Memory(it.id, it.text, it.updatedAt) } }

    /** Off: nothing is remembered and nothing that was is given to the AI. */
    val remembers: Flow<Boolean> = prefs.data.map { it[REMEMBERS] ?: true }
    suspend fun setRemembers(on: Boolean) { prefs.edit { it[REMEMBERS] = on } }

    /** For the AI: what is remembered, when that is on. */
    suspend fun known(): List<Memory> = if (remembers.first()) memories.first() else emptyList()

    /** Keeps [text]; the same fact is not kept twice. Null when it is empty, or has a password or key in it. */
    suspend fun remember(text: String): Memory? {
        val t = text.trim().take(MEMORY_MOST)
        if (t.isEmpty() || secret(t)) return null
        val now = System.currentTimeMillis()
        val had = memories.first().firstOrNull { it.text.equals(t, ignoreCase = true) }
        val e = AiMemoryEntity(had?.id ?: Ids.newId(now), t, had?.at ?: now, now)
        dao.upsertMemory(e)
        return Memory(e.id, e.text, e.updatedAt)
    }

    /** False when [text] may not be kept. */
    suspend fun changeMemory(id: String, text: String): Boolean {
        val t = text.trim().take(MEMORY_MOST)
        if (t.isEmpty() || secret(t)) return false
        val e = dao.memory(id) ?: return false
        dao.upsertMemory(e.copy(text = t, updatedAt = System.currentTimeMillis()))
        return true
    }

    suspend fun forget(id: String) = dao.deleteMemory(id)
    suspend fun forgetAll() = dao.clearMemories()

    /** Facts the user did not want remembered are not offered again. */
    suspend fun declined(): Set<String> = prefs.data.first()[DECLINED].orEmpty()
    suspend fun decline(text: String) { prefs.edit { it[DECLINED] = (it[DECLINED].orEmpty() + text.trim().take(MEMORY_MOST)).toList().takeLast(60).toSet() } }

    // ---------------------------------------------------------------- skills

    private val seeding = Mutex()

    val skills: Flow<List<Skill>> = dao.observeSkills().map { l -> l.map { it.toSkill() } }

    /** Puts in the skills that come with Lifora, each once: one the user deleted does not come back. */
    suspend fun seed() = seeding.withLock {
        val had = prefs.data.first()[SEEDED].orEmpty()
        val new = BuiltInSkills.all.filter { it.key !in had }
        if (new.isEmpty()) return@withLock
        val bn = context.resources.configuration.locales[0].language == "bn"
        val now = System.currentTimeMillis()
        val there = dao.observeSkills().first().map { it.builtIn }.toSet()
        new.filter { it.key !in there }.forEachIndexed { i, s ->
            val t = if (bn) s.bn else s.en
            dao.upsertSkill(AiSkillEntity("builtin-${s.key}", t.name, t.whenTo, t.how, builtIn = s.key, createdAt = now + i, updatedAt = now))
        }
        prefs.edit { it[SEEDED] = had + new.map { s -> s.key } }
    }

    /** The skills the AI may use, the ones used most first. */
    suspend fun usable(): List<Skill> { seed(); return skills.first().filter { it.active }.sortedByDescending { it.uses }.take(40) }

    /** Saves a new skill, or a change to the one with [id]; how it was before can be brought back. Null when it may not be kept. */
    suspend fun saveSkill(id: String?, name: String, whenTo: String, how: String): String? {
        val n = name.trim().take(60)
        val w = whenTo.trim().take(300)
        val h = how.trim().take(HOW_MOST)
        if (n.isEmpty() || h.isEmpty() || secret("$n\n$w\n$h")) return null
        val now = System.currentTimeMillis()
        val old = id?.let { dao.skill(it) }
        if (old == null) return Ids.newId(now).also { dao.upsertSkill(AiSkillEntity(it, n, w, h, createdAt = now, updatedAt = now)) }
        if (old.name != n || old.whenTo != w || old.how != h) {
            dao.change(old.copy(name = n, whenTo = w, how = h, updatedAt = now), AiSkillVersionEntity(Ids.newId(now), old.id, old.name, old.whenTo, old.how, now))
        }
        return old.id
    }

    suspend fun setEnabled(id: String, on: Boolean) { dao.skill(id)?.let { dao.upsertSkill(it.copy(enabled = on)) } }
    suspend fun setArchived(id: String, archived: Boolean) { dao.skill(id)?.let { dao.upsertSkill(it.copy(archived = archived)) } }
    suspend fun deleteSkill(id: String) = dao.deleteSkill(id)
    suspend fun used(id: String) { dao.skill(id)?.let { dao.upsertSkill(it.copy(uses = it.uses + 1, usedAt = System.currentTimeMillis())) } }
    fun versions(id: String): Flow<List<SkillVersion>> = dao.observeVersions(id).map { l -> l.map { SkillVersion(it.id, it.name, it.whenTo, it.how, it.at) } }

    /** Requests like one of these were offered as a skill and turned down. */
    suspend fun skillDeclined(words: String) { prefs.edit { it[NO_SKILL] = (it[NO_SKILL].orEmpty().lines().filter { l -> l.isNotBlank() } + words.replace('\n', ' ').take(200)).takeLast(30).joinToString("\n") } }
    suspend fun skillsDeclined(): List<String> = prefs.data.first()[NO_SKILL].orEmpty().lines().filter { it.isNotBlank() }

    private fun AiSkillEntity.toSkill() = Skill(id, name, whenTo, how, builtIn.isNotEmpty(), enabled, archived, uses, usedAt, updatedAt)

    companion object {
        const val MEMORY_MOST = 300
        const val HOW_MOST = 4_000
        private val REMEMBERS = booleanPreferencesKey("remembers")
        private val DECLINED = stringSetPreferencesKey("declined")
        private val SEEDED = stringSetPreferencesKey("seeded")
        private val NO_SKILL = stringPreferencesKey("no_skill")

        fun secret(t: String) = SecretDetect.detect(t) != null || SecretDetect.mask(t).hidden.isNotEmpty()
    }
}
