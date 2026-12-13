package com.lifora.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.lifora.app.R
import com.lifora.core.data.capture.ClipHistoryRepository
import com.lifora.core.data.capture.ClipboardHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Home-screen widget: up to five pinned clips (their names or first words); tapping one copies it. The title opens
 * the clipboard history. Only pinned clips show, because the home screen can be seen by others.
 */
class ClipsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = runCatching { build(context) }.getOrElse { RemoteViews(context.packageName, R.layout.widget_clips) }
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun build(context: Context): RemoteViews {
        val pinned = ClipHistoryRepository.from(context).clips.first().filter { it.pinned }.take(5)
        val rows = listOf(R.id.w_c1, R.id.w_c2, R.id.w_c3, R.id.w_c4, R.id.w_c5)
        return RemoteViews(context.packageName, R.layout.widget_clips).apply {
            setTextViewText(R.id.w_clips_title, "📋 " + context.getString(R.string.w_clips_title))
            setOnClickPendingIntent(R.id.w_clips_title, quickIntent(context, "clipboard"))
            rows.forEachIndexed { n, id ->
                val c = pinned.getOrNull(n)
                when {
                    c == null && n == 0 -> { setTextViewText(id, context.getString(R.string.w_clips_empty)); setViewVisibility(id, android.view.View.VISIBLE); setOnClickPendingIntent(id, quickIntent(context, "clipboard")) }
                    c == null -> setViewVisibility(id, android.view.View.GONE)
                    else -> {
                        setTextViewText(id, "📌 " + c.label.ifBlank { c.text.replace('\n', ' ') })
                        setViewVisibility(id, android.view.View.VISIBLE)
                        setOnClickPendingIntent(
                            id,
                            PendingIntent.getBroadcast(
                                context, c.id.hashCode(), Intent(context, ClipCopyReceiver::class.java).putExtra("id", c.id),
                                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/** A pinned clip tapped on the widget: copied, with "Copied". */
class ClipCopyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = ClipHistoryRepository.from(context)
                val clip = repo.clips.first().firstOrNull { it.id == id } ?: return@launch
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    ClipboardHub.copy(context.applicationContext, "clip", clip.text, confirm = false)
                    android.widget.Toast.makeText(context.applicationContext, com.lifora.core.data.R.string.clip_copied, android.widget.Toast.LENGTH_SHORT).show()
                }
                repo.used(id)
            } finally {
                pending.finish()
            }
        }
    }
}
