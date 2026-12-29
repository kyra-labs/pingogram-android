package dev.kyralabs.pingogram.core.ui.component

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

/**
 * Where [PingogramBottomSheet] is on each frame while the keyboard moves. Android tells the sheet's own window about
 * the keyboard of the screen below as well, which is still up as the sheet opens and closes only then; Robolectric has
 * no keyboard, so [keyboard] tells the window.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class BottomSheetKeyboardTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration(withoutActionBar = true)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var isOpen by mutableStateOf(false)
    private var top = 0
    private var window: View? = null
    private lateinit var focusManager: FocusManager
    private val field = FocusRequester()

    /** Robolectric's new windows aren't in touch mode, where Android gives their first field the focus at once. */
    private var canFocus = false

    @Test
    fun `a sheet rises as without a keyboard while the screen's closes`() {
        show()
        val withoutKeyboard = open { null }

        // Whether the keyboard starts to close before the sheet moves, on its way or once it is up.
        for (start in listOf(0, 4, 10, 20)) {
            assertEquals("closes from frame $start", withoutKeyboard, open { closing(it, start) })
        }
    }

    @Test
    fun `a sheet that opens halfway rises as without a keyboard too`() {
        show(values = SheetValue.entries.toSet(), contentHeight = TALL)
        val withoutKeyboard = open { null }

        assertEquals(withoutKeyboard, open { closing(it, start = 10) })
    }

    @Test
    fun `a sheet moves up for the keyboard of its own field, and down with it`() {
        show()
        val resting = open { null }.last()

        composeRule.runOnUiThread { focusField() }
        assertEquals(resting - KEYBOARD, frames { KEYBOARD }.last())

        // The field is done, its keyboard still there: the sheet waits for it to close.
        composeRule.runOnUiThread { focusManager.clearFocus() }
        assertEquals(resting - KEYBOARD, frames { null }.last())
        assertEquals(resting, frames { closing(it, start = 0) }.last())
    }

    @Test
    fun `a sheet whose field takes over the screen's keyboard rises above it in one movement`() {
        show(focusOnOpen = true)

        val tops = open { KEYBOARD }

        val highest = tops.indexOf(tops.min())
        assertTrue("$tops", tops.take(highest + 1).zipWithNext().all { (before, after) -> after <= before })
        assertEquals(windowHeight() - KEYBOARD - (CONTENT.value * density()).roundToInt(), tops.last())
    }

    private fun show(
        values: Set<SheetValue> = setOf(SheetValue.Hidden, SheetValue.Expanded),
        contentHeight: Dp = CONTENT,
        focusOnOpen: Boolean = false,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                if (isOpen) {
                    PingogramBottomSheet({}, sheetState = rememberBottomSheetState(SheetValue.Hidden, values)) {
                        val view = LocalView.current
                        DisposableEffect(view) {
                            window = view
                            onDispose { window = null }
                        }
                        focusManager = LocalFocusManager.current
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .height(contentHeight)
                                .onGloballyPositioned { top = it.positionInWindow().y.roundToInt() },
                        ) { Field(focusOnOpen) }
                    }
                }
            }
        }
        composeRule.mainClock.autoAdvance = false
    }

    @Composable
    private fun Field(focusOnOpen: Boolean) {
        BasicTextField(
            rememberTextFieldState(),
            Modifier.focusRequester(field).focusProperties { canFocus = this@BottomSheetKeyboardTest.canFocus },
        )
        if (focusOnOpen) LaunchedEffect(Unit) { focusField() }
    }

    private fun focusField() {
        canFocus = true
        field.requestFocus()
    }

    /** Opens the sheet afresh; where it is on each frame, with the keyboard as high as [keyboard] says. */
    private fun open(keyboard: (frame: Int) -> Int?): List<Int> {
        composeRule.runOnUiThread { isOpen = false }
        nextFrameUntil { window == null }
        composeRule.runOnUiThread { isOpen = true }
        nextFrameUntil { window != null }
        return frames(keyboard)
    }

    private fun frames(keyboard: (frame: Int) -> Int?): List<Int> =
        List(FRAMES) { frame ->
            keyboard(frame)?.let(::keyboard)
            nextFrame()
            top
        }

    private fun nextFrame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun nextFrameUntil(condition: () -> Boolean) {
        repeat(FRAMES) { if (!condition()) nextFrame() }
        check(condition()) { "The sheet neither opened nor closed" }
    }

    /** The keyboard up until frame [start], then closing for a quarter of a second. */
    private fun closing(
        frame: Int,
        start: Int,
    ): Int = KEYBOARD - KEYBOARD * (frame - start).coerceIn(0, CLOSING_FRAMES) / CLOSING_FRAMES

    /** The keyboard as Android tells the sheet's window: [height] pixels of it, or gone at 0. */
    private fun keyboard(height: Int) {
        val insets =
            WindowInsetsCompat
                .Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, height))
                .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                .build()
        composeRule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(checkNotNull(window), insets) }
        composeRule.waitForIdle()
    }

    private fun windowHeight() = checkNotNull(window).rootView.height

    private fun density() = composeRule.activity.resources.displayMetrics.density

    private companion object {
        const val KEYBOARD = 1_008
        const val CLOSING_FRAMES = 16
        const val FRAMES = 70
        val CONTENT = 300.dp
        val TALL = 700.dp
    }
}
