package com.lifora.app

import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.data.lock.AppLockManager
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import javax.inject.Inject

/**
 * Starts the real app on a simulated phone, walks through every 1A screen and saves screenshots
 * to app/build/screens. Catches crashes that only happen at runtime.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class AppSmokeTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var lockManager: AppLockManager

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        hilt.inject()
    }

    private fun SemanticsNodeInteractionsProvider.shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun waitText(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)

    private fun click(text: String) {
        waitText(text)
        val node = compose.onNode(hasText(text).and(androidx.compose.ui.test.hasClickAction()), useUnmergedTree = false)
        runCatching { node.performScrollTo() }
        node.performClick()
    }

    private fun clickDesc(desc: String) {
        compose.waitUntilAtLeastOneExists(hasContentDescription(desc), 10_000)
        compose.onNode(hasContentDescription(desc)).performClick()
    }

    private fun typePin(pin: String) = pin.forEach { clickDesc(it.toString()) }

    @Test
    fun walkThroughEnglish() {
        waitText("Protect with a PIN")
        compose.shot("en_01_welcome")
        click("Not now")

        waitText("Total cash")
        compose.shot("en_02_home")

        clickDesc("Capture")
        compose.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        // The home bazar card has its own quick-add field; the capture sheet's is the other one.
        compose.onNode(hasSetTextAction().and(androidx.compose.ui.test.hasText("Add to the bazar list").not())).performTextInput("Gave Rahim 5000 tk, he will return on the 15th")
        compose.shot("en_03_capture")
        click("Save to Inbox")
        // The sheet shows the result with the suggestion, then closes by itself.
        waitText("View Inbox")
        compose.shot("en_03b_capture_result")
        compose.waitUntil(45_000) { compose.onAllNodes(hasText("View Inbox")).fetchSemanticsNodes().isEmpty() }
        // The Inbox card sits below the cash, agenda and bazar cards.
        compose.waitUntil(10_000) {
            runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("1 waiting", substring = true)) }.isSuccess
        }
        waitText("1 waiting")
        compose.shot("en_04_home_after_capture")

        click("More")
        waitText("All sections")
        compose.shot("en_05_more")

        click("Inbox")
        waitText("Gave Rahim")
        compose.shot("en_06_inbox")
        // Tapping an item opens its details; leaving the editor without saving keeps it in the Inbox.
        compose.onAllNodes(hasText("Gave Rahim", substring = true))[0].performClick()
        waitText("Suggested")
        compose.shot("en_06b_inbox_detail")
        clickDesc("Open in editor")
        compose.waitForIdle()
        clickDesc("Back")
        waitText("Gave Rahim")
        compose.onAllNodes(hasText("Gave Rahim", substring = true))[0].performClick()
        waitText("Suggested")
        clickDesc("Move to Trash")
        waitText("Move to Trash?")
        compose.shot("en_06c_inbox_confirm")
        click("Delete")
        waitText("Your Inbox is empty")
        compose.shot("en_07_inbox_empty")
        clickDesc("Back")

        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("Trash"))
        click("Trash")
        waitText("days left")
        compose.shot("en_08_trash")
        clickDesc("Restore")
        waitText("Trash is empty")
        clickDesc("Back")

        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("Calendar"))
        click("Calendar")
        waitText("Task on this day")
        compose.shot("en_09_calendar")
        clickDesc("Back")

        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("Settings"))
        click("Settings")
        waitText("App lock")
        compose.shot("en_10_settings")
        click("App lock")
        waitText("Choose a new PIN")
        typePin("2580")
        compose.shot("en_11_pin_setup")
        click("Continue")
        waitText("Enter the new PIN again")
        typePin("2580")
        waitText("Change PIN")
        compose.shot("en_12_settings_lock_on")

        compose.runOnIdle { lockManager.lockNow() }
        waitText("Lifora is locked")
        compose.shot("en_13_lock")
        typePin("1111")
        waitText("Wrong PIN")
        compose.shot("en_14_lock_wrong")
        typePin("2580")
        waitText("Change PIN")

        click("Theme")
        click("Dark")
        waitText("Change PIN")
        compose.shot("en_15_settings_dark")
        clickDesc("Back")
        click("Home")
        compose.waitUntil(10_000) {
            runCatching { compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("Total cash", substring = true)) }.isSuccess
        }
        waitText("Total cash")
        compose.shot("en_16_home_dark")
    }
}
