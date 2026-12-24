package com.lifora.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.data.reminders.ReminderScheduler
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The ringing alarm's card: it stays small, and every "later" choice can be reached on narrow screens and with large text. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w360dp-h800dp-xxhdpi")
class AlarmCardTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val minutes = listOf(5, 10, 20, 30, 60)

    /** [share]: how much of the screen's height the card may take at most; null when it may scroll. */
    private fun check(name: String, font: Float, key: String, share: Float?, minute: String, other: String, last: String) {
        RuntimeEnvironment.setFontScale(font)
        compose.mainClock.autoAdvance = false // The card's ring never stops moving.
        val intent = ReminderScheduler.popupIntent(ApplicationProvider.getApplicationContext(), 7, key, "🕌 Azan: Isha", "19:15")
        ActivityScenario.launch<ReminderPopupActivity>(intent).use {
            compose.mainClock.advanceTimeBy(1_500)
            compose.onNode(isRoot()).captureRoboImage("build/screens/alarm_$name.png")
            val card = compose.onNode(hasTestTag("alarm_card")).fetchSemanticsNode().size.height
            val screen = compose.onNode(isRoot()).fetchSemanticsNode().size.height
            if (share != null) assertTrue("the card takes $card of $screen", card < screen * share)
            val cells = minutes.map { compose.onNode(hasContentDescription(minute.format(java.util.Locale.getDefault(), it))).fetchSemanticsNode() }
            assertEquals("one size", 1, cells.map { it.size.height }.toSet().size)
            assertEquals("one line", 1, cells.map { it.positionInRoot.y }.toSet().size)
            if (share == null) {
                // By finger: with the clock held still, performScrollTo would wait for ever.
                repeat(3) {
                    compose.onNode(isRoot()).performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
                    compose.mainClock.advanceTimeBy(1_500)
                }
            }
            compose.onNode(hasText(last)).assertIsDisplayed()
            compose.onNode(hasContentDescription(other)).performClick()
            compose.mainClock.advanceTimeBy(500)
            compose.onNode(hasText(minute.format(java.util.Locale.getDefault(), 45))).assertIsDisplayed()
            compose.onNode(isRoot()).captureRoboImage("build/screens/alarm_${name}_dial.png")
        }
    }

    private fun english(name: String, font: Float, key: String, share: Float?) = check(name, font, key, share, "%d min", "Another time", "Open Lifora")

    @Test fun theCardStaysSmall() = english("normal", 1f, "task:1:0", 0.45f)

    @Test fun theCardStaysSmallWithLargeText() = english("large", 1.5f, "azan:isha", 0.6f)

    @Test @Config(qualifiers = "w320dp-h480dp-xhdpi")
    fun everythingIsReachableOnASmallScreen() = english("small", 1.15f, "med:1", null)

    @Test @Config(qualifiers = "bn-w360dp-h800dp-xxhdpi")
    fun theCardStaysSmallInBangla() = check("bangla", 1.15f, "med:1", 0.5f, "%d মিনিট", "অন্য সময়", "Lifora খুলুন")

    @Test fun theDialReachesEveryUsefulTime() {
        var m = 1
        val up = generateSequence(m) { laterStep(it, true).takeIf { n -> n != it } }.toList()
        assertEquals(24 * 60, up.last())
        assertTrue(up.containsAll(listOf(5, 45, 60, 90, 120, 180, 240)))
        m = up.last()
        assertEquals("the same stops on the way down", up.reversed(), generateSequence(m) { laterStep(it, false).takeIf { n -> n != it } }.toList())
    }
}
