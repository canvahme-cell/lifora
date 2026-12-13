package com.lifora.app

import android.view.inputmethod.EditorInfo
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/**
 * The clipboard keyboard must survive Android's own order of calls: its onDestroy finishes the input view (calling
 * onFinishInputView) and view callbacks can come late. Crashed in 0.35.0 with "State is DESTROYED and cannot be moved
 * to STARTED".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class ClipKeyboardServiceTest {
    @Test fun destroyWhileTheInputViewIsShownDoesNotCrash() {
        val controller = Robolectric.buildService(ClipKeyboardService::class.java).create()
        val service = controller.get()
        service.onStartInputView(EditorInfo(), false)
        assertEquals(Lifecycle.State.RESUMED, service.lifecycle.currentState)
        controller.destroy()
        assertEquals(Lifecycle.State.DESTROYED, service.lifecycle.currentState)
        // Callbacks arriving after destroy are ignored.
        service.onFinishInputView(true)
        service.onStartInputView(EditorInfo(), false)
        assertEquals(Lifecycle.State.DESTROYED, service.lifecycle.currentState)
    }

    @Test fun destroyWithoutEverShowingDoesNotCrash() {
        val controller = Robolectric.buildService(ClipKeyboardService::class.java).create()
        controller.destroy()
        assertEquals(Lifecycle.State.DESTROYED, controller.get().lifecycle.currentState)
    }
}
