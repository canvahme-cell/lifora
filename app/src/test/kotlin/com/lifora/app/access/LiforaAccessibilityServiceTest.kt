package com.lifora.app.access

import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.app.ClipGrabActivity
import com.lifora.core.data.accessibility.A11yFeature
import com.lifora.core.data.accessibility.A11ySettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The Accessibility service does nothing while a feature is off, saves a copy when it is on, and stops cleanly. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class LiforaAccessibilityServiceTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @After fun off() = A11yFeature.entries.forEach { A11ySettings.set(app, it, false) }

    private fun click(pkg: String, text: String) = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_CLICKED).apply {
        packageName = pkg
        this.text.add(text)
    }

    @Test fun aCopyIsIgnoredWhileTheFeatureIsOff() {
        val controller = Robolectric.buildService(LiforaAccessibilityService::class.java).create()
        controller.get().onAccessibilityEvent(click("com.example.chat", "Copy"))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertNull(shadowOf(app).nextStartedActivity)
        controller.destroy()
    }

    @Test fun aCopyOpensTheQuietGrabWhenOn() {
        A11ySettings.set(app, A11yFeature.CLIPS, true)
        val controller = Robolectric.buildService(LiforaAccessibilityService::class.java).create()
        val service = controller.get()
        service.onAccessibilityEvent(click("com.example.chat", "Copy"))
        // A second copy at once is not a second grab.
        service.onAccessibilityEvent(click("com.example.chat", "Copy"))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        val started = shadowOf(app).nextStartedActivity
        assertEquals(ClipGrabActivity::class.java.name, started.component?.className)
        assertEquals(ClipGrabActivity.AUTO, started.getStringExtra("source"))
        assertNull(shadowOf(app).nextStartedActivity)
        controller.destroy()
    }

    @Test fun ownAppAndOtherClicksAreIgnored() {
        A11ySettings.set(app, A11yFeature.CLIPS, true)
        val controller = Robolectric.buildService(LiforaAccessibilityService::class.java).create()
        controller.get().onAccessibilityEvent(click("com.example.chat", "Send"))
        controller.get().onAccessibilityEvent(click(app.packageName, "Copy"))
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        assertNull(shadowOf(app).nextStartedActivity)
        controller.destroy()
    }
}
