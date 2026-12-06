package com.lifora.core.data.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import com.lifora.core.data.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a stranger or doctor may need in an emergency. Kept only on this phone. */
@Serializable
data class EmergencyInfo(
    val name: String = "",
    val bloodGroup: String = "",
    val allergies: String = "",
    val conditions: String = "",
    val medicines: String = "",
    val contacts: List<Pair<String, String>> = emptyList(),
    val note: String = "",
    val onLockScreen: Boolean = false,
) {
    val isEmpty: Boolean get() = listOf(name, bloodGroup, allergies, conditions, medicines, note).all { it.isBlank() } && contacts.isEmpty()

    fun text(c: Context): String = buildList {
        if (name.isNotBlank()) add(name)
        if (bloodGroup.isNotBlank()) add(c.getString(R.string.em_blood, bloodGroup))
        if (allergies.isNotBlank()) add(c.getString(R.string.em_allergies, allergies))
        if (conditions.isNotBlank()) add(c.getString(R.string.em_conditions, conditions))
        if (medicines.isNotBlank()) add(c.getString(R.string.em_medicines, medicines))
        contacts.filter { it.second.isNotBlank() }.forEach { (n, p) -> add("☎ " + listOf(n, p).filter { it.isNotBlank() }.joinToString(": ")) }
        if (note.isNotBlank()) add(note)
    }.joinToString("\n")
}

/**
 * The emergency card. With "show on lock screen" it is a quiet, always-there notification whose text is visible on
 * the lock screen, so it can be read without unlocking (the user chooses this).
 */
object EmergencyCard {
    private const val PREFS = "emergency"
    private const val ID = 4900
    private val json = Json { ignoreUnknownKeys = true }

    fun load(c: Context): EmergencyInfo = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("info", null)
        ?.let { runCatching { json.decodeFromString(EmergencyInfo.serializer(), it) }.getOrNull() } ?: EmergencyInfo()

    fun save(c: Context, info: EmergencyInfo) {
        val clean = info.copy(contacts = info.contacts.filter { it.first.isNotBlank() || it.second.isNotBlank() })
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("info", json.encodeToString(EmergencyInfo.serializer(), clean)).apply()
        refresh(c)
    }

    /** Shows or removes the lock-screen card (also after a restart). */
    fun refresh(c: Context) {
        val info = load(c)
        val nm = androidx.core.app.NotificationManagerCompat.from(c)
        if (!info.onLockScreen || info.isEmpty) { nm.cancel(ID); return }
        val text = info.text(c)
        val t = NotifyType.EMERGENCY
        val b = NotificationCenter.builder(c, t).setContentTitle(c.getString(R.string.em_title)).setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setOngoing(true).setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setPriority(NotificationCompat.PRIORITY_LOW)
        NotificationCenter.post(c, t, ID, b)
    }
}
