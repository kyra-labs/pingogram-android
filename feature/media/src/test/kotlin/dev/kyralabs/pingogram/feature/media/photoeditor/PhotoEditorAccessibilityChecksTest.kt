package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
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
 * The photo editor has named controls with 48 dp touch targets ([assertAccessible]), in both modes; the crop frame
 * moves and resizes through its custom actions, as a screen reader user does it, and under a finger dragging its
 * corner.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditorAccessibilityChecksTest {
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

    @Test
    fun `the controls are named and reachable, and each sends its event`() {
        show(PhotoEditorPreviewData.cropping)

        composeRule.assertAccessible()
        composeRule.onNodeWithContentDescription("Undo").performClick()
        composeRule.onNodeWithContentDescription("Redo").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Rotate left").performClick()
        composeRule.onNodeWithContentDescription("Flip").performClick()
        composeRule.onNodeWithContentDescription("Ratio Square").performClick()
        composeRule.onNodeWithContentDescription("Portrait").assertIsNotEnabled()
        composeRule.onNodeWithText("Reset").performClick()
        composeRule.onNodeWithText("Draw").performClick()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.onNodeWithContentDescription("Close").performClick()

        assertEquals(
            listOf(
                PhotoEditorEvent.Undo,
                PhotoEditorEvent.Rotate,
                PhotoEditorEvent.Flip,
                PhotoEditorEvent.ChooseRatio(CropRatio.Square),
                PhotoEditorEvent.Reset,
                PhotoEditorEvent.ChooseMode(EditorMode.Draw),
                PhotoEditorEvent.Done,
                PhotoEditorEvent.Close,
            ),
            events,
        )
    }

    @Test
    fun `the drawing options are named and reachable, and each sends its event`() {
        show(PhotoEditorPreviewData.drawn)

        composeRule.assertAccessible()
        composeRule.onNodeWithContentDescription("Marker").performClick()
        composeRule.onNodeWithContentDescription("Eraser").performClick()
        composeRule.onNodeWithContentDescription("Red").performClick()
        composeRule.onNodeWithContentDescription("Theme colour 1").assertIsSelected()
        composeRule.onNodeWithContentDescription("Line size").performSemanticsAction(SemanticsActions.SetProgress) {
            it(4f)
        }

        assertEquals(
            listOf(
                PhotoEditorEvent.ChooseTool(DrawTool.Marker),
                PhotoEditorEvent.ChooseTool(DrawTool.Eraser),
                PhotoEditorEvent.ChooseInk(Ink.Red),
                PhotoEditorEvent.ChooseSize(4),
            ),
            events,
        )
    }

    @Test
    fun `the eraser needs no ink`() {
        show(PhotoEditorPreviewData.erasing)

        composeRule.onNodeWithContentDescription("Red").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Line size").assertIsEnabled()
    }

    @Test
    fun `a screen reader moves and resizes the frame through its custom actions`() {
        show(PhotoEditorPreviewData.cropping)
        val frame = composeRule.onNodeWithContentDescription("Crop, Free, 61% of the photo").fetchSemanticsNode()
        val actions = frame.config[SemanticsActions.CustomActions].associateBy { it.label }

        listOf("Move left", "Move down", "Larger", "Smaller", "Zoom in", "Zoom out").forEach {
            actions.getValue(it).action()
        }

        val crops = events.filterIsInstance<PhotoEditorEvent.Cropped>().map { it.frame }
        assertEquals(4, crops.size)
        assertCrop(CropRect(0.03f, 0.12f, 0.81f, 0.9f), crops[0])
        assertCrop(CropRect(0.08f, 0.17f, 0.86f, 0.95f), crops[1])
        assertTrue(crops[2].width > CROP_WIDTH && crops[3].width < CROP_WIDTH)
    }

    @Test
    fun `dragging a corner resizes the frame, which goes to the view model once the finger lifts`() {
        show(PhotoEditorPreviewData.cropping)

        composeRule.onNodeWithContentDescription("Crop, Free, 61% of the photo").performTouchInput {
            // The frame's top left corner, on a photo fitted within the canvas's margin.
            val photo = Fitting(Size(width.toFloat(), height.toFloat()), MARGIN.dp.toPx()).fit(4f / 3f)
            val corner = photo.topLeft + Offset(0.08f * photo.width, 0.12f * photo.height)
            swipe(corner, corner + Offset(photo.width * 0.1f, photo.height * 0.1f))
        }

        val crop = events.filterIsInstance<PhotoEditorEvent.Cropped>().single().frame
        assertCrop(CropRect(0.18f, 0.22f, 0.86f, 0.9f), crop, tolerance = 0.01f)
    }

    private fun show(state: PhotoEditorUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PhotoEditorScreen(state = state, photo = previewEditorPhoto(), onEvent = { events += it })
            }
        }
    }

    private fun assertCrop(
        expected: CropRect,
        actual: CropRect,
        tolerance: Float = 1e-4f,
    ) {
        assertEquals(expected.left, actual.left, tolerance)
        assertEquals(expected.top, actual.top, tolerance)
        assertEquals(expected.right, actual.right, tolerance)
        assertEquals(expected.bottom, actual.bottom, tolerance)
    }

    private companion object {
        const val CROP_WIDTH = 0.78f

        /** Half the minimum touch target: the canvas's margin around the photo. */
        const val MARGIN = 24
    }
}
