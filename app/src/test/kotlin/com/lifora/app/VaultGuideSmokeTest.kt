package com.lifora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasScrollAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The document Vault (new design, sharing) and the medicine guide with your own tips. */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class VaultGuideSmokeTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        hilt.inject()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun wait(text: String) = compose.waitUntilAtLeastOneExists(hasText(text, substring = true), 45_000)

    /** Taps the first matching node that is actually on screen (lists can hold off-screen duplicates). */
    private fun click(text: String) {
        val m = hasText(text).and(hasClickAction())
        compose.waitUntilAtLeastOneExists(m, 45_000)
        val nodes = compose.onAllNodes(m)
        val count = nodes.fetchSemanticsNodes().size
        for (i in 0 until count) {
            val ok = runCatching { nodes[i].assertIsDisplayed() }.isSuccess
            if (ok) {
                nodes[i].performClick()
                return
            }
        }
        nodes.onFirst().performClick()
    }

    /** Taps the last match: a sheet's button sits above (and after) the screen behind it. */
    private fun clickTop(text: String) {
        val m = hasText(text).and(hasClickAction())
        compose.waitUntilAtLeastOneExists(m, 45_000)
        val nodes = compose.onAllNodes(m)
        nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
    }

    private fun clickDesc(desc: String) {
        compose.waitUntilAtLeastOneExists(hasContentDescription(desc), 45_000)
        compose.onAllNodes(hasContentDescription(desc)).onFirst().performClick()
    }

    private fun type(label: String?, text: String) {
        val matcher = if (label == null) hasSetTextAction() else hasSetTextAction().and(hasText(label, substring = true))
        compose.waitUntilAtLeastOneExists(matcher, 45_000)
        compose.waitForIdle()
        compose.onAllNodes(matcher).onFirst().performTextClearance()
        compose.waitForIdle()
        compose.onAllNodes(matcher).onFirst().performTextInput(text)
    }

    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text, substring = true))
    }

    @Test
    fun vaultGuideAndClock() {
        click("Not now")
        wait("Total cash")

        // Vault: summary, a new passport, its page and the share sheet. (No fingerprint on the simulated phone:
        // the Vault is opened as if unlocked.)
        com.lifora.feature.life.DocVault.open = true
        click("More")
        scrollTo("Vault")
        click("Vault")
        wait("Your documents, locked and encrypted")
        shot("vault_01_empty")
        click("New document")
        type("Title", "Rahim passport")
        click("Passport")
        click("Save")
        wait("Expire soon")
        shot("vault_02_list")
        click("Rahim passport")
        wait("Share")
        shot("vault_03_document")
        clickTop("Share")
        wait("The whole document as one PDF")
        shot("vault_04_share")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        clickDesc("Back")

        // Health guide: add a tip of your own.
        scrollTo("Health")
        click("Health")
        compose.waitUntilAtLeastOneExists(hasText("📘 Medicine guide"), 45_000)
        compose.onAllNodes(hasText("📘 Medicine guide").and(hasClickAction())).onFirst().performScrollTo().performClick()
        click("💡 Health tips")
        wait("Keep health tips from anywhere")
        click("Add a tip")
        type("Title", "Drink 8 glasses of water")
        click("Save")
        // Back in the guide: the tip is first, marked as the user's own.
        wait("★ Mine")
        shot("guide_01_tips")
        clickDesc("Back")
    }
}
