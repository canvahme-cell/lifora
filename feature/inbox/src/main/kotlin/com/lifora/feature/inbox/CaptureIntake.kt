package com.lifora.feature.inbox

/**
 * Which capture a result belongs to. "Write more" and new shared text start a new capture; a save that was still
 * running for the earlier one may finish, but its result must not replace the new capture. Pure, unit tested.
 */
class CaptureGate {
    var current: Int = 0
        private set

    /** A new capture starts; returns its number. */
    fun next(): Int = ++current

    /** Whether a result of capture [gen] may still be shown. */
    fun owns(gen: Int): Boolean = gen == current
}

/** The text the floating sheet was given (selected text, or Share's subject and text). Pure, unit tested. */
object SharedText {
    const val PROCESS_TEXT = "android.intent.action.PROCESS_TEXT"
    const val SEND = "android.intent.action.SEND"

    fun from(action: String?, processText: CharSequence?, subject: String?, text: String?): String = when (action) {
        PROCESS_TEXT -> processText?.toString().orEmpty()
        SEND -> listOfNotNull(subject, text).filter { it.isNotBlank() }.distinct().joinToString("\n")
        else -> ""
    }.trim().take(5000)
}
