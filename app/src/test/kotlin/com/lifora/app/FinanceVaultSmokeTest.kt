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

/** Walks through money, dues, reports, people and the Secrets vault on a simulated phone. */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w400dp-h860dp-xxhdpi")
class FinanceVaultSmokeTest {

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

    /** Scrolls whichever list holds [text] until it is on screen. */
    private fun reveal(text: String) {
        compose.waitUntilAtLeastOneExists(hasText(text), 45_000)
        val lists = compose.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())
        for (i in 0 until lists.fetchSemanticsNodes().size) runCatching { lists[i].performScrollToNode(hasText(text)) }
    }

    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText(text, substring = true))
    }

    @Test
    fun moneyDuesReportsAndVault() {
        click("Not now")
        wait("Total cash")
        click("Finance")
        click("Accounts")
        reveal("Business units")
        click("Business units")
        click("New business")
        type("Name", "Fish business")
        shot("fin_00_business_sheet")
        click("Save")
        wait("Fish business")
        clickDesc("Back")

        // Finance: empty month.
        click("Transactions")
        wait("No transactions this month")
        shot("fin_01_empty")

        // Expense: 850 for groceries.
        click("Add transaction")
        wait("New transaction")
        type(null, "850")
        click("Choose a category")
        wait("Groceries")
        shot("fin_02_category_sheet")
        click("Groceries")
        click("Nobody")
        type("Name", "Karim")
        clickTop("Save")
        compose.waitUntilDoesNotExist(hasText("Add person"), 45_000)
        type("Note", "Weekly bazar")
        shot("fin_03_expense_form")
        click("Save")
        wait("Weekly bazar")

        // Income: 2000.
        click("Add transaction")
        click("Income")
        type(null, "2000")
        click("Choose a category")
        click("Sales")
        click("Save")
        wait("Sales")
        shot("fin_04_transactions")

        // Due: Rahim owes 5000, pays 2000.
        click("Dues")
        wait("No dues yet")
        click("Add due")
        wait("New due")
        click("Choose a person")
        wait("Karim")
        click("Add person")
        type("Name", "Rahim")
        clickTop("Save")
        compose.waitUntilDoesNotExist(hasText("Add person"), 45_000)
        type(null, "5000")
        type("What for", "Loan, returns on the 15th")
        shot("fin_05_due_form")
        click("Save")
        wait("Remaining")
        click("Add payment")
        wait("Record in an account")
        type(null, "2000")
        clickTop("Save")
        wait("Payments")
        shot("fin_06_due_detail")
        clickDesc("Back")
        wait("To receive")
        shot("fin_07_dues")

        click("Reports")
        wait("PDF report")
        scrollTo("Income vs expense")
        wait("Income vs expense")
        shot("fin_08_reports")
        click("Accounts")
        wait("Cash in hand")
        shot("fin_09_accounts")

        // Secrets vault.
        click("More")
        click("Secrets")
        wait("Create your vault")
        type("Master password", "correct horse battery")
        type("Repeat master password", "correct horse battery")
        shot("sec_01_setup")
        click("Create vault")
        wait("Your recovery code")
        shot("sec_02_recovery")
        click("I've saved it")
        click("Unlock")
        wait("Your vault is empty")
        click("New item")
        wait("What do you want to save?")
        shot("sec_03_templates")
        click("GitHub / Git account")
        type("Title", "GitHub canvahme")
        type("Username", "canvahme-cell")
        type("Password", "s3cret-pass-word")
        shot("sec_04_editor")
        click("Save")
        wait("Favourites")
        shot("sec_05_list")
        click("GitHub canvahme")
        wait("canvahme-cell")
        shot("sec_06_detail")
        clickDesc("Back")
        clickDesc("Lock")
        wait("Vault is locked")
        shot("sec_07_locked")
    }
}
