package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drawing on the photo editor's canvas: a finger's line goes to the view model once, on lift, in fractions of the
 * photo; the eraser sends the lines it touched; a second finger drops the line; screen readers hear how many lines
 * there are and can clear them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PhotoEditorDrawingTest {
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
    private var primary = 0

    @Test
    fun `a line goes to the view model on lift, in fractions of the photo and its crop's width`() {
        show(PhotoEditorPreviewData.drawing)
        var pen = 0f
        var crop = Rect.Zero

        composeRule.onNodeWithContentDescription("Drawing, 0 strokes").performTouchInput {
            crop = shownCrop()
            pen = 4.dp.toPx()
            swipe(crop.center - Offset(crop.width / 4f, 0f), crop.center + Offset(crop.width / 4f, 0f))
        }

        val stroke = events.filterIsInstance<PhotoEditorEvent.Drew>().single().stroke
        assertEquals(StrokeTool.Pen, stroke.tool)
        assertEquals(primary, stroke.color)
        assertEquals(pen / minOf(crop.width, crop.height), stroke.width, 1e-4f)
        // A straight line keeps its ends: a quarter of the crop either side of its centre, in the photo's fractions.
        assertEquals(2, stroke.pointCount)
        assertEquals(0.08f + 0.25f * 0.78f, stroke.points[0], TOLERANCE)
        assertEquals(0.12f + 0.5f * 0.78f, stroke.points[1], TOLERANCE)
        assertEquals(0.08f + 0.75f * 0.78f, stroke.points[2], TOLERANCE)
        assertEquals(0.12f + 0.5f * 0.78f, stroke.points[3], TOLERANCE)
    }

    @Test
    fun `the marker draws three times as wide at half alpha`() {
        show(PhotoEditorPreviewData.drawing.copy(drawing = DrawSettings(DrawTool.Marker, Ink.Red, size = 0)))
        var marker = 0f
        var crop = Rect.Zero
        val canvas = composeRule.onNodeWithContentDescription("Drawing, 0 strokes")
        canvas.performTouchInput { crop = shownCrop() }
        val on = crop.center + Offset(0f, crop.height / 8f)
        val photo = Color(canvas.captureToImage().toPixelMap()[on.x.toInt(), on.y.toInt()].toArgb())

        canvas.performTouchInput {
            marker = 3 * 2.dp.toPx()
            down(crop.center)
            repeat(STEPS) { moveTo(crop.center + Offset(0f, crop.height / 4f * (it + 1) / STEPS)) }
        }
        // While the finger is down, the line shows over the photo at half the ink's alpha.
        val drawn = canvas.captureToImage().toPixelMap()[on.x.toInt(), on.y.toInt()]
        canvas.performTouchInput { up() }

        val red = Color(RED)
        assertEquals(1f, drawn.alpha, CHANNEL)
        assertEquals((red.red + photo.red) / 2f, drawn.red, CHANNEL)
        assertEquals((red.green + photo.green) / 2f, drawn.green, CHANNEL)
        assertEquals((red.blue + photo.blue) / 2f, drawn.blue, CHANNEL)
        val stroke = events.filterIsInstance<PhotoEditorEvent.Drew>().single().stroke
        assertEquals(StrokeTool.Marker, stroke.tool)
        assertEquals(RED, stroke.color)
        assertEquals(marker / minOf(crop.width, crop.height), stroke.width, 1e-4f)
    }

    @Test
    fun `the eraser sends the lines it touched, and nothing when it touched none`() {
        val lines = persistentListOf(ACROSS, PhotoStroke(StrokeTool.Pen, RED, WIDTH, floatArrayOf(0.2f, 0.2f)))
        val state =
            PhotoEditorUiState(
                edit = PhotoEditorPreviewData.drawing.edit.copy(strokes = lines),
                mode = EditorMode.Draw,
                drawing = DrawSettings(tool = DrawTool.Eraser),
                sourceAspect = 4f / 3f,
            )
        show(state)

        composeRule.onNodeWithContentDescription("Drawing, 2 strokes").performTouchInput {
            val crop = shownCrop()
            // Down the crop's right edge, where no line is; then across the middle one.
            swipe(Offset(crop.right - 1f, crop.top + 1f), Offset(crop.right - 1f, crop.center.y - crop.height / 4f))
            swipe(crop.center - Offset(0f, crop.height / 4f), crop.center + Offset(0f, crop.height / 4f))
        }

        assertEquals(listOf(PhotoEditorEvent.Erased(setOf(0))), events)
    }

    @Test
    fun `a second finger drops the line`() {
        show(PhotoEditorPreviewData.drawing)

        composeRule.onNodeWithContentDescription("Drawing, 0 strokes").performTouchInput {
            val crop = shownCrop()
            down(0, crop.center)
            moveTo(0, crop.center + Offset(crop.width / 8f, 0f))
            down(1, crop.center - Offset(0f, crop.height / 4f))
            moveTo(0, crop.center + Offset(crop.width / 4f, 0f))
            up(0)
            up(1)
        }

        assertEquals(emptyList<PhotoEditorEvent>(), events)
    }

    @Test
    fun `a cancelled line sends nothing`() {
        show(PhotoEditorPreviewData.drawing)

        composeRule.onNodeWithContentDescription("Drawing, 0 strokes").performTouchInput {
            val crop = shownCrop()
            down(crop.center)
            moveTo(crop.center + Offset(crop.width / 4f, 0f))
            cancel()
        }

        assertEquals(emptyList<PhotoEditorEvent>(), events)
    }

    @Test
    fun `a line the edit does not take stops showing`() {
        show(PhotoEditorPreviewData.drawing.copy(drawing = DrawSettings(DrawTool.Pen, Ink.Red, size = 4)))
        var middle = Offset.Zero

        val canvas = composeRule.onNodeWithContentDescription("Drawing, 0 strokes")
        canvas.performTouchInput {
            val crop = shownCrop()
            middle = crop.center
            swipe(crop.center - Offset(crop.width / 4f, 0f), crop.center + Offset(crop.width / 4f, 0f))
        }
        composeRule.waitForIdle()

        // The view model here keeps the edit as it was: once the line has had its frames, the photo shows again.
        assertEquals(1, events.size)
        val pixels = canvas.captureToImage().toPixelMap()
        assertNotEquals(RED, pixels[middle.x.toInt(), middle.y.toInt()].toArgb())
    }

    @Test
    fun `screen readers hear how many lines there are and clear them`() {
        val edit = PhotoEditorPreviewData.drawing.edit.copy(strokes = persistentListOf(ACROSS))
        show(PhotoEditorPreviewData.drawing.copy(edit = edit))

        val canvas = composeRule.onNodeWithContentDescription("Drawing, 1 stroke").fetchSemanticsNode()
        canvas.config[SemanticsActions.CustomActions].single { it.label == "Clear drawing" }.action()

        assertEquals(listOf(PhotoEditorEvent.ClearDrawing), events)
    }

    private fun show(state: PhotoEditorUiState) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                primary = MaterialTheme.colorScheme.primary.toArgb()
                PhotoEditorCanvas(state, previewEditorPhoto(), onEvent = { events += it }, Modifier.fillMaxSize())
            }
        }
    }

    /** Where the 4 : 3 crop shows while drawing: fitted within the canvas's margin. */
    private fun TouchInjectionScope.shownCrop(): Rect =
        Fitting(Size(width.toFloat(), height.toFloat()), MARGIN.dp.toPx()).fit(4f / 3f)

    private companion object {
        const val TOLERANCE = 0.005f
        const val STEPS = 8

        /** One step of an 8-bit colour channel, and a little for rounding. */
        const val CHANNEL = 2f / 255f
        const val WIDTH = 0.01f

        /** Half the minimum touch target: the canvas's margin around the photo. */
        const val MARGIN = 24

        /** `DrawingInk.Red`. */
        const val RED = 0xFFE53935.toInt()

        /** A line across the crop's middle, a quarter of it either side of its centre. */
        val ACROSS = PhotoStroke(StrokeTool.Pen, RED, WIDTH, floatArrayOf(0.275f, 0.51f, 0.665f, 0.51f))
    }
}
