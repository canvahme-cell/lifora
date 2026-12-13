package com.lifora.core.data.capture

import android.view.inputmethod.EditorInfo
import com.lifora.core.model.clip.Clip
import com.lifora.core.model.clip.ClipKind

/** The clipboard keyboard's small rules, pure and unit tested. */
object ClipKeyboardRules {
    /** What ↵ does in a field: its own action (Search, Send, Go…) when it has one, otherwise a new line (null). */
    fun enterAction(imeOptions: Int): Int? {
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnter = imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        return if (noEnter || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) null else action
    }

    /** The keyboard's chips: all, pinned, or one kind (links, numbers, codes, text). */
    fun filter(clips: List<Clip>, chip: String): List<Clip> = when (chip) {
        "PINNED" -> clips.filter { it.pinned }
        "ALL" -> clips
        "NUMBER" -> clips.filter { it.kind == ClipKind.PHONE || it.kind == ClipKind.OTP || it.kind == ClipKind.AMOUNT }
        else -> clips.filter { it.kind.name == chip }
    }
}
