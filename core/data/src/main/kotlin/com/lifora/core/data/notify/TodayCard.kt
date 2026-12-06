package com.lifora.core.data.notify

import android.content.Context
import androidx.core.app.NotificationCompat
import com.lifora.core.data.R

/**
 * Today on the lock screen: today's prayer times (with the next jamaat) and the tasks still to do, as a quiet,
 * always-there notification that can be read without unlocking. Off until turned on in Settings → Notifications.
 */
object TodayCard {
    private const val PREFS = "today_card"
    private const val ID = 4901

    fun enabled(c: Context): Boolean = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)

    fun setEnabled(c: Context, on: Boolean) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()
        if (!on) androidx.core.app.NotificationManagerCompat.from(c).cancel(ID)
    }

    /** [prayers]: one line of times; [tasks]: what is left today. */
    fun show(c: Context, title: String, prayers: String, tasks: List<String>) {
        if (!enabled(c)) return
        val lines = buildList {
            if (prayers.isNotBlank()) add(prayers)
            if (tasks.isEmpty()) add(c.getString(R.string.today_no_tasks)) else tasks.take(5).forEach { add("• $it") }
        }
        val text = lines.joinToString("\n")
        val t = NotifyType.EMERGENCY
        val b = NotificationCenter.builder(c, t).setContentTitle(title).setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setOngoing(true).setSilent(true).setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setPriority(NotificationCompat.PRIORITY_LOW)
        NotificationCenter.post(c, t, ID, b)
    }
}
