package com.lifora.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.lifora.core.data.capture.ClipboardHub

/**
 * A see-through screen that is open for a moment: Android lets an app read the clipboard only while it is in front,
 * so the notification's "Save copied", the Quick Settings tile and the bubble open this, it saves what is copied into
 * the clipboard history, says so, and closes. Text selected in another app ("Keep in Lifora clipboard") or shared to
 * "Lifora clipboard" is saved straight away without reading the clipboard.
 */
class ClipGrabActivity : ComponentActivity() {
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val given = when (intent?.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        }
        if (!given.isNullOrBlank()) {
            done = true
            val source = if (intent?.action == Intent.ACTION_PROCESS_TEXT) "select" else "share"
            ClipboardHub.save(applicationContext, given, source) { r -> say(r) }
            finish()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || done) return
        done = true
        val source = intent?.getStringExtra("source") ?: "tile"
        // A copy seen by the Accessibility service: saved without a word (Android already said "Copied").
        if (source == AUTO) ClipboardHub.grabNew(applicationContext) {}
        else ClipboardHub.grab(applicationContext, source) { r -> say(r) }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        const val AUTO = "auto"
    }

    private fun say(r: ClipboardHub.Grab) {
        val app = applicationContext
        val msg = when (r) {
            ClipboardHub.Grab.SAVED -> com.lifora.core.data.R.string.cb_saved
            ClipboardHub.Grab.EMPTY -> com.lifora.core.data.R.string.cb_nothing
            ClipboardHub.Grab.SENSITIVE -> com.lifora.core.data.R.string.cb_private
            ClipboardHub.Grab.NOT_KEPT -> com.lifora.core.data.R.string.cb_not_kept
        }
        android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show() }
    }
}
