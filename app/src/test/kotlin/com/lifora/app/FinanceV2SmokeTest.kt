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

/** Business page, accounts per business, a credit sale and the customer page. */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class FinanceV2SmokeTest {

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
    /** Scrolls whichever list holds [text] until it is on screen. */
    private fun reveal(text: String) {
        compose.waitUntilAtLeastOneExists(hasText(text), 45_000)
        val lists = compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())
        for (i in 0 until lists.fetchSemanticsNodes().size) runCatching { lists[i].performScrollToNode(hasText(text)) }
    }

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
    fun businessSaleAndCustomer() {
        click("Not now")
        wait("Total cash")
        click("Finance")
        click("Accounts")
        // Where money goes when nothing is said.
        reveal("Default accounts")
        click("Default accounts")
        wait("Usual business")
        shot("md_01_defaults")
        click("Spends from")
        wait("Cash · Personal")
        shot("md_02_pick")
        click("Cash · Personal")
        compose.waitUntilDoesNotExist(hasText("Cash · Personal"), 45_000)
        compose.waitUntilAtLeastOneExists(hasText("Cash in hand"), 45_000)
        clickDesc("Back")
        reveal("Business units")
        click("Business units")
        click("New business")
        type("Name", "Fish")
        click("Save")
        wait("Fish")
        click("Fish")
        wait("Its money in each account")
        shot("v2_01_business_empty")
        click("Add account")
        type("Account name", "bKash Fish")
        click("Save")
        wait("bKash Fish")

        // A sale of 20 kg at 250, 3,000 received now, the rest on credit.
        click("New sale")
        wait("Add item")
        click("Add item")
        click("Type a new item")
        type("Item", "Rui fish")
        type("Qty", "20")
        type("Price", "250")
        type("Cost per unit", "180")
        type("Received now", "3000")
        click("Customer")
        type("Name", "Rahim")
        clickTop("Save")
        compose.waitUntilDoesNotExist(hasText("Add person"), 45_000)
        wait("On credit")
        shot("v2_02_sale_form")
        click("Save")
        compose.waitForIdle()
        runCatching { scrollTo("Sales and purchases") }
        wait("Sales and purchases")
        shot("v2_03_business_page")

        // Transaction form: business first, then only its accounts.
        click("Expense")
        wait("Paid from")
        shot("v2_04_expense_form")
        clickDesc("Back")

        // Customer page with the credit and statement.
        wait("Top customers")
        click("Rahim")
        wait("Statement")
        shot("v2_05_customer")
    }
}
