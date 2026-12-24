package com.lifora.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lifora.core.common.MoneyInput
import com.lifora.core.common.NumberStyle
import com.lifora.core.designsystem.theme.LiforaTheme
import com.lifora.core.ui.AmountField
import com.lifora.core.ui.AppFormatter
import com.lifora.core.ui.LiforaTextField
import com.lifora.core.ui.LocalAppFormatter
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale

/** The calculator keypad under an amount field, by touch. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w360dp-h780dp-xxhdpi")
class CalcKeypadTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val amount = mutableStateOf("")
    private val qty = mutableStateOf("")

    private fun show(bangla: Boolean = false) = compose.setContent {
        val f = AppFormatter(Locale(if (bangla) "bn" else "en"), NumberStyle(banglaDigits = bangla))
        CompositionLocalProvider(LocalAppFormatter provides f) {
            LiforaTheme {
                Column {
                    AmountField(amount.value, { amount.value = it }, "৳")
                    LiforaTextField(qty.value, { qty.value = MoneyInput.sanitize(it, 3) }, "Qty", keyboardType = KeyboardType.Decimal, decimals = 3)
                }
            }
        }
    }

    private fun open(field: Int) = compose.onAllNodes(hasSetTextAction())[field].performClick()
    private fun press(vararg keys: String) = keys.forEach { compose.onNodeWithTag("calc_$it").performScrollTo().performClick() }
    private fun done(text: String = "Done") { compose.onNodeWithText(text).performScrollTo().performClick(); compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() } }
    private fun shot(name: String) { compose.waitForIdle(); compose.onAllNodes(isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("build/screens/$name.png") }

    @Test
    fun aSumGoesIntoTheFieldAsItsResult() {
        show()
        open(0)
        press("4", "5", "0", "+", "1", "2", "0", "×", "2")
        compose.onNodeWithTag("calc_result", useUnmergedTree = true).assertTextContains("= 690")
        shot("calc_01_sum")
        done()
        assertEquals("690", amount.value)
    }

    @Test
    fun whatIsThereIsCarriedOnOrReplaced() {
        amount.value = "500"; qty.value = "2"
        show()
        open(0); press("+", "1", "0", "%"); done()
        assertEquals("550", amount.value)
        open(0); press("7"); done()
        assertEquals("7", amount.value)
        open(0); done()
        assertEquals("only looking changes nothing", "7", amount.value)
        open(1); press("1", "÷", "3"); done()
        assertEquals("a weight keeps three places", "0.333", qty.value)
        open(1); press("C"); done()
        assertEquals("", qty.value)
    }

    @Test
    fun anUnfinishedSumIsNotTaken() {
        show()
        open(0)
        press("5", "+")
        compose.onNodeWithTag("calc_result", useUnmergedTree = true).assertTextContains("Finish the sum")
        press("⌫", "÷", "0")
        compose.onNodeWithTag("calc_result", useUnmergedTree = true).assertTextContains("Cannot divide by zero")
        shot("calc_02_error")
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        assertEquals("", amount.value)
    }

    @Test
    fun aScreenReaderAndARealKeyboardWorkToo() {
        show()
        compose.onAllNodes(hasSetTextAction())[1].performTextInput("12.5")
        assertEquals("12.5", qty.value)
        compose.onAllNodes(hasSetTextAction())[0].performSemanticsAction(SemanticsActions.OnClick)
        press("9")
        done()
        assertEquals("9", amount.value)
    }

    @Test
    @Config(qualifiers = "bn-w360dp-h640dp-xhdpi")
    fun inBangla() {
        amount.value = "12500"
        show(bangla = true)
        open(0)
        press("-", "1", "0", "%")
        shot("calc_03_bangla")
        done("হয়েছে")
        assertEquals("11250", amount.value)
    }
}
