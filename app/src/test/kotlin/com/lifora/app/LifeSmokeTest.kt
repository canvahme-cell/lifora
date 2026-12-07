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

/** Walks through tasks, projects, notes, price book and search on a simulated phone. */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class LifeSmokeTest {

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
    fun tasksProjectsNotesPricesAndSearch() {
        click("Not now")
        wait("Total cash")

        // Tasks: quick add and full editor.
        click("Tasks")
        wait("Quick task for today")
        shot("life_01_tasks_empty")
        type("Quick task", "Pay electricity bill")
        clickDesc("Add")
        wait("Pay electricity bill")
        click("New task")
        type("Title", "Call the plumber")
        shot("life_02_task_editor")
        click("Save")
        wait("Quick task for today")
        click("All")
        wait("Call the plumber")
        shot("life_03_tasks")

        // Projects.
        click("More")
        click("Projects")
        wait("No projects yet")
        click("New project")
        type("Project name", "Shop renovation")
        click("Save")
        compose.waitUntilDoesNotExist(hasText("Project name"), 45_000)
        wait("Shop renovation")
        shot("life_04_projects")
        clickDesc("Back")

        // Notes.
        wait("Projects")
        click("Notes & Journal")
        wait("No notes yet")
        click("New note")
        type("Title", "Fish feed formula")
        click("Save")
        compose.waitUntilDoesNotExist(hasText("Preview"), 45_000)
        wait("Fish feed formula")
        shot("life_05_notes")
        clickDesc("Back")

        // Price book: product and a checked price.
        wait("Projects")
        scrollTo("Price Book")
        click("Price Book")
        wait("Know what everything costs")
        clickDesc("New product")
        type("Product name", "Fresh milk")
        click("Save")
        compose.waitUntilDoesNotExist(hasText("Product name"), 45_000)
        click("Fresh milk")
        wait("Add price")
        click("Add price")
        wait("Price paid")
        type(null, "90")
        shot("life_06_price_sheet")
        clickTop("Save")
        compose.waitUntilDoesNotExist(hasText("Price paid"), 45_000)
        wait("Lowest")
        shot("life_07_product")
        clickDesc("Back")
        wait("Add a price")
        clickDesc("Back")

        // Search finds all of them.
        click("Home")
        clickDesc("Search")
        type(null, "milk")
        wait("Fresh milk")
        shot("life_08_search")
    }
}
