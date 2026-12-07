package com.lifora.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What kind of thing just happened: it picks the colour and icon of the message. */
enum class FeedbackKind { CREATED, SAVED, DELETED, PAID, DONE, ADDED, INFO, WARNING }

/**
 * One short message after an action ("Napa added to the bazar list"). [titleRes] is a string resource (with [args]);
 * [title] is used when no resource fits. An optional button ([actionRes] + [action]) offers Undo / Open / View.
 */
data class FeedbackEvent(
    val kind: FeedbackKind,
    val titleRes: Int = 0,
    val args: List<Any> = emptyList(),
    val title: String = "",
    val detail: String = "",
    val actionRes: Int = 0,
    val action: (() -> Unit)? = null,
    val at: Long = System.currentTimeMillis(),
)

/**
 * The app-wide stream of "what just happened" messages. Screens and view models call [show]; the app shell shows each
 * one as a short animated card at the top that leaves by itself.
 */
object Feedback {
    private val _events = MutableSharedFlow<FeedbackEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<FeedbackEvent> = _events.asSharedFlow()

    /** Set by UI tests that tap the top bar right after an action; nothing is shown while true. */
    @Volatile var muted: Boolean = false

    fun show(e: FeedbackEvent) {
        if (!muted) _events.tryEmit(e)
    }

    fun show(kind: FeedbackKind, titleRes: Int, vararg args: Any, detail: String = "", actionRes: Int = 0, action: (() -> Unit)? = null) =
        show(FeedbackEvent(kind, titleRes, args.toList(), detail = detail, actionRes = actionRes, action = action))

    /** Work for a message's button (e.g. Undo) that outlives the screen that showed it. */
    private val scope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    fun later(block: suspend () -> Unit): () -> Unit = { scope.launch { runCatching { block() } } }

    fun text(kind: FeedbackKind, title: String, detail: String = "", actionRes: Int = 0, action: (() -> Unit)? = null) =
        show(FeedbackEvent(kind, title = title, detail = detail, actionRes = actionRes, action = action))
}

/** Opens the bazar list from anywhere (set by the app shell, used by message buttons such as "Open list"). */
object BazarLink {
    var opener: (() -> Unit)? = null
    var tripOpener: ((String) -> Unit)? = null
    fun open() { opener?.invoke() }
    fun openTrip(id: String) { tripOpener?.invoke(id) }
}
