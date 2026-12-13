package com.lifora.core.data.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lifora.core.data.R
import com.lifora.core.model.clip.Clip

/**
 * "📋 Lifora clipboard" in the notifications (when turned on): **Save copied** opens a see-through screen for a moment,
 * long enough for Android to let Lifora read what was copied in another app, and **History** opens the list. The
 * expanded notification shows the last three clips (hidden on the lock screen).
 */
object ClipNotification {
    const val CHANNEL = "clipboard"
    private const val ID = 7_303
    /** The see-through screen that saves what is copied (in the app module). */
    const val GRAB_CLASS = "com.lifora.app.ClipGrabActivity"

    fun grabIntent(context: Context, source: String): Intent = Intent().setClassName(context.packageName, GRAB_CLASS)
        .putExtra("source", source).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

    fun show(context: Context, s: ClipSettings, latest: List<Clip>) {
        val nmc = NotificationManagerCompat.from(context)
        if (!s.enabled || !s.notification || !com.lifora.core.data.notify.NotificationCenter.canPost(context)) {
            nmc.cancel(ID); return
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.cb_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        }
        val grab = PendingIntent.getActivity(context, ID, grabIntent(context, "notif"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val history = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            PendingIntent.getActivity(
                context, ID + 1,
                launch.setAction("com.lifora.app.QUICK").setData(android.net.Uri.parse("lifora://quick/clipboard"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        val style = NotificationCompat.InboxStyle()
        latest.forEach { style.addLine(it.text.replace('\n', ' ').take(60)) }
        val b = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_lifora)
            .setContentTitle("📋 " + context.getString(R.string.cb_title)).setContentText(context.getString(R.string.cb_text))
            .setOngoing(true).setSilent(true).setPriority(NotificationCompat.PRIORITY_LOW).setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(history ?: grab)
            .addAction(0, context.getString(R.string.cb_save_copied), grab)
        history?.let { b.addAction(0, context.getString(R.string.cb_history), it) }
        if (latest.isNotEmpty()) b.setStyle(style)
        runCatching { nmc.notify(ID, b.build()) }
    }
}
