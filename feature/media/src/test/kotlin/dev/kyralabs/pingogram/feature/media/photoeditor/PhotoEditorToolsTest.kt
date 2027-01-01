package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.kyralabs.pingogram.core.testing.RecordingHaptics
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Choosing a new ratio, mode, tool or size ticks, as a choice in a connected button group does
 * (`docs/DESIGN_SYSTEM.md` §5), and the one already chosen does not; "Portrait" ticks as it goes on and off; the size
 * slider follows a finger across its stops.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditorToolsTest {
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

    private val events = mutableListOf<PhotoEditorEvent>()
    private val haptics = RecordingHaptics()

    @Test
    fun `choosing a ratio ticks`() {
        show()

        composeRule.onNodeWithContentDescription("Ratio Square").performClick()

        assertEquals(listOf(PhotoEditorEvent.ChooseRatio(CropRatio.Square)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
    }

    @Test
    fun `switching to Draw ticks`() {
        show()

        composeRule.onNodeWithText("Draw").performClick()

        assertEquals(listOf(PhotoEditorEvent.ChooseMode(EditorMode.Draw)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), haptics.played)
    }

    @Test
    fun `the ratio, mode or tool already chosen does not tick`() {
        show()

        composeRule.onNodeWithContentDescription("Ratio Free").performClick()
        composeRule.onNodeWithText("Crop").performClick()
        composeRule.onNodeWithContentDescription("Pen").performClick()

        assertEquals(3, events.size)
        assertEquals(emptyList<Any>(), haptics.played)
    }

    @Test
    fun `Portrait ticks as it goes on and off`() {
        show(CropRatio.ThreeTwo)
        val portrait = composeRule.onNodeWithContentDescription("Portrait")

        portrait.performClick().assertIsOn()
        assertEquals(listOf(HapticFeedbackType.ToggleOn), haptics.played)

        portrait.performClick().assertIsOff()
        assertEquals(listOf(HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff), haptics.played)
        assertEquals(List(2) { PhotoEditorEvent.TogglePortrait }, events)
    }

    @Test
    fun `a finger drawn along the size slider goes through every size, ticking at each`() {
        show()

        composeRule.onNodeWithContentDescription("Line size").performTouchInput {
            // The slider's bounds reach past the window's edges: from a tenth in to a tenth from the end.
            swipe(percentOffset(0.1f, 0.5f), percentOffset(0.9f, 0.5f), durationMillis = 800)
        }

        // From the middle size, the finger comes down on the thinnest, then drags through to the thickest.
        val sizes = events.filterIsInstance<PhotoEditorEvent.ChooseSize>().map { it.size }
        assertEquals(listOf(0, 1, 2, 3, 4), sizes)
        assertEquals(List(5) { HapticFeedbackType.SegmentTick }, haptics.played)
    }

    private fun show(ratio: CropRatio = CropRatio.Free) {
        composeRule.setContent {
            var state by remember { mutableStateOf(PhotoEditorUiState(sourceAspect = 1.5f, ratio = ratio)) }
            val onEvent = { event: PhotoEditorEvent ->
                events += event
                if (event is PhotoEditorEvent.ChooseSize) {
                    state = state.copy(drawing = state.drawing.copy(size = event.size))
                }
                if (event == PhotoEditorEvent.TogglePortrait) state = state.copy(portrait = !state.portrait)
            }
            PingogramTheme {
                CompositionLocalProvider(*haptics.provided()) {
                    Column(Modifier.fillMaxWidth()) {
                        CropOptions(state, onEvent, enabled = true)
                        Row { ModeToggles(state, onEvent, vertical = false) }
                        DrawOptions(state, onEvent, enabled = true)
                    }
                }
            }
        }
    }
}
