package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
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
 * Drawing recomposes nothing while the finger moves (`docs/adr/0054-photo-editor.md` §6, `docs/PERFORMANCE.md` §4):
 * the line under the finger lives in the stroke node and is drawn in the draw phase, and the lines a rub touches hide
 * through state read only there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditorRecompositionTest {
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

    private val counter = RecompositionCounter()

    @Test
    fun `drawing a line recomposes nothing until it lifts`() {
        assertNoRecomposition(PhotoEditorPreviewData.drawn, "Drawing, 3 strokes")
    }

    @Test
    fun `a rub across the lines recomposes nothing until it lifts`() {
        assertNoRecomposition(PhotoEditorPreviewData.erasing, "Drawing, 3 strokes")
    }

    /** Moves a finger across [state]'s canvas (named [canvas]) and back, and finds no composable composed again. */
    private fun assertNoRecomposition(
        state: PhotoEditorUiState,
        canvas: String,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PhotoEditorScreen(state = state, photo = previewEditorPhoto(), onEvent = {})
            }
        }
        composeRule.waitForIdle()
        counter.start()
        // The counter knows a composable once it has composed after start: a first stroke shows it everything a stroke
        // could compose again, then the second one counts.
        stroke(canvas)
        composeRule.waitForIdle()
        counter.reset()

        stroke(canvas, lift = false)
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), counter.recomposedOwnFunctions)
        composeRule.onNodeWithContentDescription(canvas).performTouchInput { up() }
    }

    /** A finger down in [canvas]'s middle, across the preview's zigzag and marker and back, lifted if [lift]. */
    private fun stroke(
        canvas: String,
        lift: Boolean = true,
    ) = composeRule.onNodeWithContentDescription(canvas).performTouchInput {
        down(center)
        repeat(STEPS) { moveTo(center + Offset(0f, height * (it + 1) / (STEPS * 4f))) }
        repeat(STEPS) { moveTo(center - Offset(width * (it + 1) / (STEPS * 4f), 0f)) }
        if (lift) up()
    }

    private companion object {
        const val STEPS = 10
    }
}
