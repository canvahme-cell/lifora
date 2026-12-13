package com.lifora.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow

/** Something another app shared with Lifora (text or a link → Inbox, a photo → receipt scan). */
sealed interface Shared {
    data class Text(val text: String) : Shared
    data class Image(val uri: Uri) : Shared
    /** A home-screen widget button: expense, income, note or scan. */
    data class Quick(val what: String) : Shared
    /** New text was copied in another app: ask whether to bring it to the Inbox (not read yet). */
    data object ClipOffer : Shared
}

object SharedIntake {
    val pending = MutableStateFlow<Shared?>(null)

    /** When Lifora comes to the front: if something new was copied in another app, offer it (without reading it). */
    fun checkClipboard(context: android.content.Context) {
        if (pending.value != null) return
        // Only in the clipboard's "ask first" mode; "save by itself" keeps copies without asking.
        val clips = runCatching { com.lifora.core.data.capture.ClipHistoryRepository.from(context).settings.value }.getOrNull()
        if (clips != null && clips.capture != "ASK") return
        if (com.lifora.core.data.capture.ClipOffer.check(context)) pending.value = Shared.ClipOffer
    }

    fun accept(intent: Intent?) {
        if (intent?.action == com.lifora.app.widget.QUICK_ACTION) {
            intent.data?.lastPathSegment?.let { pending.value = Shared.Quick(it) }
            return
        }
        if (intent?.action != Intent.ACTION_SEND) return
        val type = intent.type.orEmpty()
        if (type.startsWith("image/")) {
            @Suppress("DEPRECATION")
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra(Intent.EXTRA_STREAM)
            uri?.let { pending.value = Shared.Image(it) }
        } else {
            val text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT))
                .filter { it.isNotBlank() }.distinct().joinToString("\n")
            if (text.isNotBlank()) pending.value = Shared.Text(text)
        }
    }
}
