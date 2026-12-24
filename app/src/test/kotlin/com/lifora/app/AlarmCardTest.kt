package com.lifora.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.isRoot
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

/** The ringing alarm's card: every "later" choice keeps its shape and can be reached on narrow screens and with large text. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w360dp-h800dp-xxhdpi")
class AlarmCardTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun check(name: String, font: Float, choices: List<String>, last: String) {
        RuntimeEnvironment.setFontScale(font)
        compose.mainClock.autoAdvance = false // The card's ring never stops moving.
        val intent = ReminderScheduler.popupIntent(ApplicationProvider.getApplicationContext(), 7, "azan:isha", "🕌 Azan: Isha", "19:15")
        ActivityScenario.launch<ReminderPopupActivity>(intent).use {
            compose.mainClock.advanceTimeBy(1_500)
            compose.onNode(isRoot()).captureRoboImage("build/screens/alarm_$name.png")
            val boxes = choices.map { compose.onNode(hasText(it).and(hasClickAction())).fetchSemanticsNode().size }
            assertEquals("one height: $boxes", 1, boxes.map { it.height }.toSet().size)
            assertTrue("wider than tall: $boxes", boxes.all { it.width > it.height })
            // By finger: with the clock held still, performScrollTo would wait for ever.
            repeat(3) {
                compose.onNode(isRoot()).performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
                compose.mainClock.advanceTimeBy(1_500)
            }
            compose.onNode(isRoot()).captureRoboImage("build/screens/alarm_${name}_end.png")
            compose.onNode(hasText(last)).assertIsDisplayed()
        }
    }

    private val english = listOf("5 min", "10 min", "20 min", "30 min", "1 hr")

    @Test fun choicesKeepTheirShape() = check("normal", 1f, english, "Open Lifora")

    @Test fun choicesKeepTheirShapeWithLargeText() = check("large", 1.5f, english, "Open Lifora")

    @Test @Config(qualifiers = "w320dp-h480dp-xhdpi")
    fun everythingIsReachableOnASmallScreen() = check("small", 1.15f, english, "Open Lifora")

    @Test @Config(qualifiers = "bn-w360dp-h800dp-xxhdpi")
    fun choicesKeepTheirShapeInBangla() = check("bangla", 1.15f, listOf("৫ মিনিট", "১০ মিনিট", "২০ মিনিট", "৩০ মিনিট", "১ ঘণ্টা"), "Lifora খুলুন")
}
