package com.lifora.core.data

import android.view.inputmethod.EditorInfo
import com.lifora.core.data.capture.ClipKeyboardRules
import com.lifora.core.model.clip.Clip
import com.lifora.core.model.clip.ClipKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipKeyboardRulesTest {
    @Test fun enterUsesTheFieldsOwnAction() {
        assertEquals(EditorInfo.IME_ACTION_SEARCH, ClipKeyboardRules.enterAction(EditorInfo.IME_ACTION_SEARCH))
        assertEquals(EditorInfo.IME_ACTION_SEND, ClipKeyboardRules.enterAction(EditorInfo.IME_ACTION_SEND))
        // A message box with "no enter action": a new line.
        assertNull(ClipKeyboardRules.enterAction(EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertNull(ClipKeyboardRules.enterAction(EditorInfo.IME_ACTION_UNSPECIFIED))
    }

    private fun clip(id: String, kind: ClipKind, pinned: Boolean = false) = Clip(id, id, kind, id, "focus", pinned = pinned, createdAt = 0, lastUsedAt = 0)

    @Test fun chipsFilterTheClips() {
        val l = listOf(clip("a", ClipKind.TEXT, pinned = true), clip("b", ClipKind.LINK), clip("c", ClipKind.OTP), clip("d", ClipKind.PHONE))
        assertEquals(listOf("a"), ClipKeyboardRules.filter(l, "PINNED").map { it.id })
        assertEquals(listOf("b"), ClipKeyboardRules.filter(l, "LINK").map { it.id })
        assertEquals(listOf("c", "d"), ClipKeyboardRules.filter(l, "NUMBER").map { it.id })
        assertEquals(4, ClipKeyboardRules.filter(l, "ALL").size)
    }
}
