package com.lifora.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.feature.inbox.QuickAdd
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The assistant's button inside Lifora, in Bangla: its window, coming back to it, and every form its "+" leads to. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "bn-w400dp-h860dp-xxhdpi")
class AssistInAppTest {
    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        com.lifora.core.common.Feedback.muted = true
        FakeKeystore.install()
        hilt.inject()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png")
    }

    private fun there(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun home() {
        // The welcome is shown once; settings outlive a test.
        compose.waitUntil(20_000) { there("এখন না") || there("মোট নগদ") }
        if (there("এখন না")) compose.onNode(hasText("এখন না").and(hasClickAction())).performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Lifora AI", substring = true), 10_000)
    }

    @Test
    fun theButtonOpensTheWindowAndTheWorkIsThereAgain() {
        home()
        shot("as_20_home")
        compose.onNode(hasContentDescription("Lifora AI", substring = true)).performClick()
        compose.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        compose.onNode(hasSetTextAction()).performTextInput("আধা কথা")
        shot("as_21_sheet")
        compose.onNode(hasContentDescription("লুকান (কিছু হারাবে না)")).performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Lifora AI: একটা কাজ বাকি আছে", substring = true), 10_000)
        shot("as_22_dot")
        compose.onNode(hasContentDescription("Lifora AI: একটা কাজ বাকি আছে", substring = true)).performClick()
        compose.waitUntilAtLeastOneExists(hasSetTextAction().and(hasText("আধা কথা")), 10_000)
        compose.onNode(hasContentDescription("নতুন কিছু যোগ করুন")).performClick()
        compose.waitUntilAtLeastOneExists(hasText("রসিদ স্ক্যান"), 10_000)
        shot("as_23_add")
        compose.onNode(hasText("লক্ষ্য").and(hasClickAction())).performScrollTo().performClick()
        compose.waitUntilDoesNotExist(hasText("রসিদ স্ক্যান"), 10_000)
        shot("as_24_goal")
    }

    @Test
    fun everythingInTheListOpensItsOwnForm() {
        home()
        QuickAdd.entries.forEach { a ->
            compose.runOnIdle { SharedIntake.pending.value = Shared.Quick("add-" + a.name) }
            compose.waitUntil("${a.name} was taken", 10_000) { compose.waitForIdle(); SharedIntake.pending.value == null }
            compose.waitForIdle()
            compose.waitUntil("${a.name} opened nothing", 10_000) { !there(HOME) }
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil("back from ${a.name}", 10_000) { there(HOME) }
        }
    }

    @Test
    fun whatThereIsOpensToBeReadOrChanged() {
        home()
        QuickAdd.entries.filter { it.name !in setOf("RECEIPT", "TRANSFER") }.forEach { a ->
            listOf(true, false).forEach { edit ->
                compose.runOnIdle { SharedIntake.pending.value = Shared.Existing(a, "gone", edit) }
                compose.waitUntil("${a.name} was taken", 10_000) { compose.waitForIdle(); SharedIntake.pending.value == null }
                compose.waitUntil("${a.name} opened nothing", 10_000) { compose.waitForIdle(); !there(HOME) }
                compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil("back from ${a.name}", 10_000) { there(HOME) }
            }
        }
    }

    @Test
    fun itsSettings() {
        home()
        compose.onNode(hasText("আরও").and(hasClickAction())).performClick()
        compose.waitUntilAtLeastOneExists(hasText("সব বিভাগ"), 10_000)
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("সেটিংস"))
        compose.onNode(hasText("সেটিংস").and(hasClickAction())).performClick()
        compose.waitUntilAtLeastOneExists(hasText("অ্যাপ লক", substring = true), 10_000)
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("নিশ্চিত হলে নিজেই সেভ করবে", substring = true))
        shot("as_25_settings")
    }

    private companion object {
        /** Only on Home ("মোট নগদ" alone is also said in the transfer form). */
        const val HOME = "মোট নগদ · সব অ্যাকাউন্ট"
    }
}
