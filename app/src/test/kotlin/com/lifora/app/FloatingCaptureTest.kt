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
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import android.content.Intent
import androidx.test.core.app.ApplicationProvider

/** The floating capture opened from the text selection menu ("Lifora"): shows the text, saves it, shows the result. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class FloatingCaptureTest {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        hilt.inject()
    }

    @Test
    fun selectedTextGoesToTheInbox() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), QuickCaptureActivity::class.java)
            .setAction(Intent.ACTION_PROCESS_TEXT)
            .putExtra(Intent.EXTRA_PROCESS_TEXT, "Lunch 250 tk at Star Kabab")
        ActivityScenario.launch<QuickCaptureActivity>(intent).use {
            compose.waitUntilAtLeastOneExists(hasText("Lunch 250 tk", substring = true), 10_000)
            compose.waitUntilAtLeastOneExists(hasText("Suggestion", substring = true), 10_000)
            compose.waitForIdle()
            compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/fc_01_floating.png")
            compose.onNode(hasText("Save to Inbox").and(androidx.compose.ui.test.hasClickAction())).performClick()
            compose.waitUntilAtLeastOneExists(hasText("Saved to Inbox"), 10_000)
            compose.waitForIdle()
            compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/fc_02_saved.png")
        }
    }
}
