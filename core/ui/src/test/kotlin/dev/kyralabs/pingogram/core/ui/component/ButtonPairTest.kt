package dev.kyralabs.pingogram.core.ui.component

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [ButtonPair]: side by side at the ends or both at the end while both fit on one line, whatever the font size, else
 * stacked with the primary above, each as wide as the pair; screen readers and the Tab key follow what is seen.
 * A part can be a row of buttons.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ButtonPairTest {
    // Declares the activity to Robolectric, as ui-test-manifest would.
    @get:Rule(order = 0)
    val activityRegistration =
        object : ExternalResource() {
            override fun before() {
                val application = RuntimeEnvironment.getApplication()
                shadowOf(application.packageManager)
                    .addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
            }
        }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var width by mutableStateOf(WIDTH)
    private var secondary by mutableStateOf("Cancel")
    private var primary by mutableStateOf("Save")

    /** With a text, the primary part is a row: a button with it, then the [primary] one with a weight. */
    private var companion by mutableStateOf<String?>(null)
    private var placement by mutableStateOf(ButtonPairPlacement.Ends)
    private var direction by mutableStateOf(LayoutDirection.Ltr)
    private lateinit var inputModes: InputModeManager

    @Test
    fun `two that fit stand at the two ends`() {
        setPair()

        assertEquals(pair().left, button(secondary).left, 0f)
        assertEquals(pair().right, button(primary).right, 0f)
        assertEquals(button(secondary).center.y, button(primary).center.y, HALF_PIXEL)
    }

    @Test
    fun `two that fit stand together at the end`() {
        placement = ButtonPairPlacement.End
        setPair()

        assertEquals(pair().right, button(primary).right, 0f)
        assertEquals(SPACE, button(primary).left - button(secondary).right, 0f)
        assertEquals(button(secondary).center.y, button(primary).center.y, HALF_PIXEL)
    }

    @Test
    fun `right to left, the ends are mirrored`() {
        direction = LayoutDirection.Rtl
        setPair()

        assertEquals(pair().right, button(secondary).right, 0f)
        assertEquals(pair().left, button(primary).left, 0f)

        composeRule.runOnIdle { placement = ButtonPairPlacement.End }

        assertEquals(pair().left, button(primary).left, 0f)
        assertEquals(SPACE, button(secondary).left - button(primary).right, 0f)
    }

    @Test
    fun `they stand side by side down to the width they need and stack below it`() {
        setPair()
        val needed = button(secondary).width + SPACE + button(primary).width

        composeRule.runOnIdle { width = needed.toDp() }
        assertEquals(needed, pair().width, 0f)
        assertEquals(button(secondary).top, button(primary).top, 0f)

        composeRule.runOnIdle { width = (needed - 1).toDp() }
        assertStacked()
    }

    @Test
    fun `long texts stack at the normal font size, in either placement`() {
        secondary = LONG_SECONDARY
        primary = LONG_PRIMARY
        setPair()

        assertStacked()

        composeRule.runOnIdle { placement = ButtonPairPlacement.End }

        assertStacked()
    }

    @Test
    @Config(fontScale = 2f)
    fun `short texts stay side by side at 200 percent font`() {
        setPair()

        assertEquals(button(secondary).top, button(primary).top, 0f)
        assertEquals(pair().left, button(secondary).left, 0f)
        assertEquals(pair().right, button(primary).right, 0f)
    }

    @Test
    fun `side by side, screen readers go from the secondary to the primary`() {
        setPair()

        assertEquals(id(primary), next(secondary))
    }

    @Test
    fun `stacked, screen readers go from the primary to the secondary`() {
        width = NARROW
        setPair()

        assertStacked()
        assertEquals(id(secondary), next(primary))
    }

    @Test
    fun `both have a name and a large enough touch target, side by side and stacked`() {
        setPair()
        composeRule.assertAccessible()

        composeRule.runOnIdle { width = NARROW }
        assertStacked()
        composeRule.assertAccessible()
    }

    @Test
    fun `side by side, the Tab key goes from the secondary to the primary`() {
        setPair()

        assertTabGoesThrough(BEFORE, secondary, primary, AFTER)
    }

    @Test
    fun `stacked, the Tab key goes from the primary to the secondary`() {
        width = NARROW
        setPair()

        assertStacked()
        assertTabGoesThrough(BEFORE, primary, secondary, AFTER)
    }

    @Test
    fun `once they stack, the Tab key follows`() {
        setPair()

        composeRule.runOnIdle { width = NARROW }

        assertStacked()
        assertTabGoesThrough(BEFORE, primary, secondary, AFTER)
    }

    @Test
    fun `side by side, a row of buttons as one part keeps its natural width`() {
        setPair()
        val natural = button(primary).width

        composeRule.runOnIdle { companion = COMPANION }

        assertEquals(natural, button(primary).width, 0f)
        assertEquals(pair().left, button(secondary).left, 0f)
        assertEquals(pair().right, button(primary).right, 0f)
        assertEquals(SPACE, button(primary).left - button(COMPANION).right, 0f)
        assertTabGoesThrough(BEFORE, secondary, COMPANION, primary, AFTER)
    }

    @Test
    fun `stacked, a row of buttons as one part is as wide as the pair`() {
        width = NARROW_FOR_ROW
        companion = COMPANION
        setPair()

        assertEquals(pair().left, button(COMPANION).left, 0f)
        assertEquals(SPACE, button(primary).left - button(COMPANION).right, 0f)
        assertEquals(pair().right, button(primary).right, 0f)
        assertEquals("the space between", SPACE, button(secondary).top - button(primary).bottom, 0f)
        assertEquals(pair().left to pair().right, button(secondary).left to button(secondary).right)
        assertTabGoesThrough(BEFORE, COMPANION, primary, secondary, AFTER)
    }

    @Test
    fun `stacked, screen readers go through a row of buttons before the secondary`() {
        width = NARROW_FOR_ROW
        companion = COMPANION
        setPair()

        assertEquals(id(primary), next(COMPANION))
        assertEquals(id(secondary), next(primary))
    }

    private fun setPair() =
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Column(Modifier.width(width)) {
                        TextButton(onClick = {}) { Text(BEFORE) }
                        ButtonPair(
                            secondary = { TextButton(onClick = {}) { Text(secondary) } },
                            primary = { Primary() },
                            modifier = Modifier.testTag(PAIR),
                            sideBySide = placement,
                        )
                        TextButton(onClick = {}) { Text(AFTER) }
                    }
                }
            }
        }

    @Composable
    private fun Primary() {
        val beside = companion
        if (beside == null) {
            Button(onClick = {}) { Text(primary) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                TextButton(onClick = {}) { Text(beside) }
                Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(primary) }
            }
        }
    }

    private fun assertStacked() {
        val above = button(primary)
        val below = button(secondary)
        assertEquals("the space between", SPACE, below.top - above.bottom, 0f)
        listOf(above, below).forEach {
            assertEquals(pair().left, it.left, 0f)
            assertEquals(pair().right, it.right, 0f)
        }
    }

    /** The Tab key moves the focus from the first of [texts] to each next one. */
    private fun assertTabGoesThrough(vararg texts: String) {
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        composeRule.onNodeWithText(texts.first()).requestFocus()
        texts.drop(1).forEach {
            composeRule.onRoot().performKeyInput { pressKey(Key.Tab) }
            composeRule.onNodeWithText(it).assertIsFocused()
        }
    }

    private fun pair(): Rect = composeRule.onNodeWithTag(PAIR).fetchSemanticsNode().boundsInRoot

    /** The button's place with its touch target, which is what the layout measures. */
    private fun button(text: String): Rect = composeRule.onNodeWithText(text).fetchSemanticsNode().touchBoundsInRoot

    private fun id(text: String): Int = composeRule.onNodeWithText(text).fetchSemanticsNode().id

    /** The id of the node screen readers move to after the button with [text]. */
    private fun next(text: String): Int {
        val node = composeRule.onNodeWithText(text).fetchSemanticsNode()
        val root: RootForTest = checkNotNull(node.root)
        root.forceAccessibilityForTesting(true)
        val provider = (root as ViewRootForTest).view.accessibilityNodeProvider
        val info = checkNotNull(provider.createAccessibilityNodeInfo(node.id))
        provider.addExtraDataToAccessibilityNodeInfo(node.id, info, TRAVERSAL_BEFORE, null)
        return info.extras.getInt(TRAVERSAL_BEFORE, -1)
    }

    private fun Float.toDp(): Dp = with(composeRule.density) { this@toDp.toDp() }

    private companion object {
        const val PAIR = "pair"
        const val BEFORE = "Before"
        const val AFTER = "After"
        const val COMPANION = "Other"
        val WIDTH = 379.dp
        val NARROW = 120.dp
        val NARROW_FOR_ROW = 200.dp

        /** `spacing.small` at this screen's density. */
        const val SPACE = 24f
        const val HALF_PIXEL = 0.5f
        const val LONG_SECONDARY = "Remove it from this phone"
        const val LONG_PRIMARY = "Keep it on this phone for later"
        const val TRAVERSAL_BEFORE = "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"
    }
}
