package com.lifora.core.data.reminders

import android.content.Context
import com.lifora.core.model.records.InsistState
import org.json.JSONObject

/** Reminders that are still waiting for an answer (kept across restarts). */
internal class InsistStore(context: Context) {
    private val p = context.getSharedPreferences("insist", Context.MODE_PRIVATE)

    fun get(key: String): InsistState? = p.getString(key, null)?.let { s ->
        runCatching {
            val o = JSONObject(s)
            InsistState(key, o.getString("t"), o.optString("x"), o.getLong("s"), o.optInt("c", 1), o.optString("a"))
        }.getOrNull()
    }

    fun put(s: InsistState) = p.edit().putString(s.key, JSONObject().put("t", s.title).put("x", s.text).put("s", s.startedAt).put("c", s.count).put("a", s.alert).toString()).apply()

    fun remove(key: String) = p.edit().remove(key).apply()

    fun all(): List<InsistState> = p.all.keys.mapNotNull { get(it) }
}
