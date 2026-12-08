package com.lifora.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.ui.SmartTimeDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime

/** The smart clock: 12-hour, ready times, and a time written in everyday words is understood. */
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h860dp-xxhdpi")
class SmartClockTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(onPick: (LocalTime) -> Unit) = compose.setContent {
        LiforaTheme(darkTheme = false, dynamicColor = false) {
            SmartTimeDialog("Reminder time", LocalTime.of(8, 0), onPick = onPick, onDismiss = {}, relative = true)
        }
    }

    @Test
    fun wordsBecomeATime() {
        var picked: LocalTime? = null
        show { picked = it }
        compose.waitUntilAtLeastOneExists(hasText("Ready times"), 10_000)
        compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/clock_01_smart.png")
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("9:30 pm")
        compose.waitForIdle()
        compose.onAllNodesWithText("Save").onFirst().performScrollTo().performClick()
        assertEquals(LocalTime.of(21, 30), picked)
    }

    @Test
    @Config(qualifiers = "bn-w400dp-h860dp-xxhdpi")
    fun banglaWords() {
        var picked: LocalTime? = null
        show { picked = it }
        compose.waitUntilAtLeastOneExists(hasText("তৈরি সময়"), 10_000)
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("রাত সাড়ে নয়টা")
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/clock_02_smart_bn.png")
        compose.onAllNodesWithText("সংরক্ষণ").onFirst().performScrollTo().performClick()
        assertEquals(LocalTime.of(21, 30), picked)
    }
}
