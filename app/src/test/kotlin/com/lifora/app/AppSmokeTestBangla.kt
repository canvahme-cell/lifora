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
 * The same app start in Bangla: checks that Bangla strings and digits render.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "bn-w400dp-h860dp-xxhdpi")
class AppSmokeTestBangla {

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
    fun walkThroughBangla() {
        waitText("পিন দিয়ে সুরক্ষিত করুন")
        compose.shot("bn_01_welcome")
        click("এখন না")
        waitText("মোট নগদ")
        compose.shot("bn_02_home")
        click("হিসাব")
        waitText("লেনদেন")
        compose.shot("bn_02b_finance")
        click("রিপোর্ট")
        waitText("এই মাস")
        compose.shot("bn_02c_reports")
        click("আরও")
        waitText("সব বিভাগ")
        compose.shot("bn_03_more")
        compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performScrollToNode(hasText("সেটিংস"))
        click("সেটিংস")
        waitText("অ্যাপ লক")
        compose.shot("bn_04_settings")
    }
}
