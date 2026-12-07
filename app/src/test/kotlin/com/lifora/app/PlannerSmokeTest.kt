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

/** Bills, budgets, calendar, habits, goals and the Assistant on a simulated phone. */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class PlannerSmokeTest {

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
    fun billsBudgetsCalendarHabitsGoalsAssistant() {
        click("Not now")
        wait("Total cash")

        // Recurring bill and budget.
        click("Finance")
        click("Accounts")
        scrollTo("Recurring bills")
        click("Recurring bills")
        wait("New bill")
        click("New bill")
        type("Name (e.g. House rent)", "House rent")
        type(null, "8000")
        shot("p_01_recurring_editor")
        click("Save")
        wait("Mark paid")
        shot("p_02_recurring_list")
        clickDesc("Back")
        scrollTo("Budgets")
        click("Budgets")
        click("New budget")
        type(null, "10000")
        clickTop("Save")
        wait("All spending")
        shot("p_03_budgets")
        clickDesc("Back")

        // Calendar, habits, goals.
        click("More")
        scrollTo("Calendar")
        click("Calendar")
        wait("Task on this day")
        wait("House rent")
        shot("p_04_calendar")
        clickDesc("Back")
        scrollTo("Habits")
        click("Habits")
        click("New habit")
        type("Habit", "Walk 30 minutes")
        clickTop("Save")
        wait("Walk 30 minutes")
        clickDesc("Done today")
        wait("1 days")
        shot("p_05_habits")
        clickDesc("Back")
        scrollTo("Goals")
        click("Goals")
        click("New goal")
        type("Goal", "Eid savings")
        type("Target", "50000")
        clickTop("Save")
        wait("Eid savings")
        shot("p_06_goals")
        clickDesc("Back")

        // Assistant without a key asks for one.
        scrollTo("Assistant")
        click("Assistant")
        wait("Connect an AI")
        shot("p_07_assistant")
        click("Add key")
        wait("Connections")
        shot("p_08_ai_settings")
    }

    @Test
    fun accountScreenOpens() {
        compose.waitForIdle()
        if (compose.onAllNodes(hasText("Not now")).fetchSemanticsNodes().isNotEmpty()) click("Not now")
        wait("Total cash")
        clickDesc("Settings")
        click("Account & sync")
        wait("Create account")
        shot("p_09_account")
    }
}
