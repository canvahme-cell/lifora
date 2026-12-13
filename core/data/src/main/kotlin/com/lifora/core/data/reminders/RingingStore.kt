package com.lifora.core.data.reminders

import android.content.Context
import com.lifora.core.model.records.AlarmCycle
import com.lifora.core.model.records.Ringing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * The alarms that are ringing now or resting before they ring again, kept across restarts. The alarm service, the
 * reminder card, the notification buttons and the in-app banner all read and change this one list.
 */
object RingingStore {
    private const val PREFS = "ringing_alarms"
    private val state = MutableStateFlow<List<Ringing>?>(null)

    fun flow(c: Context): StateFlow<List<Ringing>?> {
        load(c)
        return state
    }

    fun all(c: Context): List<Ringing> = load(c)

    fun get(c: Context, id: Int): Ringing? = all(c).firstOrNull { it.id == id }

    fun hasKey(c: Context, key: String): Boolean {
        val base = key.removePrefix("snooze:")
        return all(c).any { it.key.removePrefix("snooze:") == base }
    }

    @Synchronized
    fun update(c: Context, change: (List<Ringing>) -> List<Ringing>): List<Ringing> {
        val next = change(load(c))
        state.value = next
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", encode(next)).apply()
        return next
    }

    fun ring(c: Context, id: Int, key: String, title: String, text: String, sound: String, now: Long, ringMs: Long): List<Ringing> =
        update(c) { AlarmCycle.ring(it, id, key, title, text, sound, now, ringMs) }

    fun answer(c: Context, id: Int): List<Ringing> = update(c) { AlarmCycle.answer(it, id) }

    @Synchronized
    private fun load(c: Context): List<Ringing> {
        state.value?.let { return it }
        val s = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null)
        val l = s?.let { decode(it) }.orEmpty()
        state.value = l
        return l
    }

    private fun encode(l: List<Ringing>): String = JSONArray().apply {
        l.forEach { r ->
            put(
                JSONObject().put("id", r.id).put("k", r.key).put("t", r.title).put("x", r.text).put("s", r.sound)
                    .put("a", r.startedAt).put("q", r.quietAt).put("c", r.cycle),
            )
        }
    }.toString()

    private fun decode(s: String): List<Ringing> = runCatching {
        val a = JSONArray(s)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Ringing(o.getInt("id"), o.optString("k"), o.optString("t"), o.optString("x"), o.optString("s"), o.optLong("a"), o.optLong("q"), o.optInt("c", 1))
        }
    }.getOrDefault(emptyList())
}
