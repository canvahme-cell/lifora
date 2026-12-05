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
    /** A copied / selected bKash, Nagad, Rocket or bank message. */
    data class Money(val text: String) : Shared
}

object SharedIntake {
    val pending = MutableStateFlow<Shared?>(null)

    /**
     * When Lifora comes to the front with a money SMS in the clipboard (long-press → Copy in any messages app), offers
     * to add it. Each message is offered once.
     */
    fun checkClipboard(context: android.content.Context) {
        if (pending.value != null) return
        runCatching {
            val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
            val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
            if (text.length !in 15..1500) return
            val msg = com.lifora.core.model.finance.MoneyMessages.parse("", text) ?: return
            if (com.lifora.core.data.capture.MoneyCapture.firstTime(context, msg, text)) pending.value = Shared.Money(text)
        }
    }

    fun accept(intent: Intent?) {
        if (intent?.action == Intent.ACTION_PROCESS_TEXT) {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                pending.value = if (com.lifora.core.model.finance.MoneyMessages.parse("", text) != null) Shared.Money(text) else Shared.Text(text)
            }
            return
        }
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
