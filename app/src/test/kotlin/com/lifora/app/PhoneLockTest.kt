package com.lifora.app

import android.app.AlarmManager
import android.app.NotificationManager
import android.media.AudioManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.common.NumberStyle
import com.lifora.core.data.accessibility.A11ySettings
import com.lifora.core.data.lock.PhoneLock
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.model.smart.LockTime
import com.lifora.core.model.smart.PhoneLockPlan
import com.lifora.core.ui.AppFormatter
import com.lifora.core.ui.LocalAppFormatter
import com.lifora.feature.settings.PhoneLockScreen
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The phone's own lock: its alarms, what holds it back, its notification and its page. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w360dp-h900dp-xhdpi")
class PhoneLockTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private var locks = 0
    private val now = System.currentTimeMillis()

    private fun helper(on: Boolean) = Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (on) app.packageName + "/" + A11ySettings.SERVICE else "")
    private fun alarm() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.filter { shadowOf(it.operation).savedIntent.action == PhoneLock.ACTION_CHECK }
    private fun notes() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.map { shadowOf(it).contentTitle.toString() }

    @Before fun setUp() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        helper(true)
        PhoneLock.change(app, now) { PhoneLockPlan() }
        PhoneLock.locker = { locks++; true }
    }

    @After fun tearDown() { PhoneLock.locker = null; PhoneLock.change(app) { PhoneLockPlan() } }

    @Test
    fun warnsAMinuteBeforeAndThenLocksOnce() {
        PhoneLock.change(app, now) { it.start(now, 30) }
        assertEquals(now + 29 * 60_000, alarm().single().triggerAtMs)
        assertEquals(listOf("Phone lock timer"), notes())
        PhoneLock.check(app, now + 29 * 60_000)
        assertEquals("only warned", 0, locks)
        assertEquals(listOf("The phone locks in a minute"), notes())
        assertEquals(now + 30 * 60_000, alarm().single().triggerAtMs)
        PhoneLock.check(app, now + 30 * 60_000)
        assertEquals(1, locks)
        assertTrue(alarm().isEmpty() && notes().isEmpty())
        PhoneLock.check(app, now + 30 * 60_000 + 1_000)
        assertEquals(1, locks)
    }

    @Test
    fun aCallHoldsItBack() {
        PhoneLock.change(app, now) { it.start(now, 5) }
        audio.mode = AudioManager.MODE_IN_CALL
        PhoneLock.check(app, now + 5 * 60_000)
        assertEquals(0, locks)
        audio.mode = AudioManager.MODE_NORMAL
        PhoneLock.check(app, now + 7 * 60_000)
        assertEquals(1, locks)
    }

    @Test
    fun theNotificationsButtonsMoveItOrCallItOff() {
        PhoneLock.change(app, now) { it.start(now, 5) }
        fun press(title: String) {
            val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
            n.actions.first { it.title == title }.actionIntent.send()
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        press("10 more minutes")
        assertEquals(now + 15 * 60_000, PhoneLock.load(app).timerAt)
        press("Not now")
        assertNull(PhoneLock.load(app).timerAt)
        assertTrue(alarm().isEmpty() && notes().isEmpty())
    }

    @Test
    fun withoutTheHelperItSaysSo() {
        PhoneLock.locker = null
        PhoneLock.change(app, now) { it.start(now, 5) }
        helper(false)
        PhoneLock.check(app, now + 5 * 60_000)
        assertEquals(listOf("The phone was not locked"), notes())
    }

    @Test
    fun theServiceLocksWhileItRuns() {
        PhoneLock.locker = null
        val c = Robolectric.buildService(com.lifora.app.access.LiforaAccessibilityService::class.java).create()
        com.lifora.app.access.LiforaAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(c.get())
        assertNotNull(PhoneLock.locker)
        PhoneLock.locker!!.invoke()
        assertEquals(listOf(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN), shadowOf(c.get()).globalActionsPerformed)
        c.destroy()
        assertNull(PhoneLock.locker)
    }

    private fun show(bangla: Boolean) = compose.setContent {
        CompositionLocalProvider(LocalAppFormatter provides AppFormatter(Locale(if (bangla) "bn" else "en"), NumberStyle(banglaDigits = bangla))) { LiforaTheme { PhoneLockScreen({}, {}) } }
    }
    private fun shot(name: String) { compose.onNode(isRoot()).captureRoboImage("build/screens/$name.png") }

    @Test
    fun thePage() {
        PhoneLock.change(app) { it.withTimes(listOf(LockTime("a", "23:00"), LockTime("b", "14:30", setOf(6, 7), on = false)), now) }
        show(false)
        shot("lock_01_page")
        compose.onNodeWithText("45").performClick()
        compose.onNodeWithContentDescription("More time").performClick()
        compose.onNodeWithText("50").assertExists()
        compose.onNodeWithText("Start").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("+10 min")).fetchSemanticsNodes().isNotEmpty() }
        shot("lock_02_running")
        assertEquals(50.0, (PhoneLock.load(app).timerAt!! - System.currentTimeMillis()) / 60_000.0, 0.5)
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertNull(PhoneLock.load(app).timerAt)
    }

    @Test
    @Config(qualifiers = "bn-w360dp-h900dp-xhdpi")
    fun thePageInBangla() {
        PhoneLock.change(app) { it.withTimes(listOf(LockTime("a", "23:00", setOf(5))), now) }
        show(true)
        shot("lock_03_bangla")
    }

    @Test
    fun withoutTheHelperThePageAsksForIt() {
        helper(false)
        show(false)
        shot("lock_04_helper")
        compose.onNodeWithText("Start").performScrollTo().assertIsNotEnabled()
    }
}
