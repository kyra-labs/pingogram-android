package dev.kyralabs.pingogram.feature.media.photoeditor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.photoeditor.CropGeometry.toRect
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
 * Cropping on the photo editor's canvas (`docs/adr/0054-photo-editor.md` §5, §7): a handle resizes the frame and the
 * inside moves it, a touch elsewhere does nothing, a second finger hands over to the pinch; screen readers move and
 * resize it and hear it described; the canvas follows each new edit.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class CropInteractionTest {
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
    fun `a corner dragged in resizes the frame from it`() {
        show(PhotoEdit())

        canvas("Crop, Free, 100% of the photo").performTouchInput {
            val photo = photo()
            swipe(photo.bottomRight - Offset(1f, 1f), photo.bottomRight - Offset(photo.width / 4f, photo.height / 4f))
        }

        assertFrame(CropRect(0f, 0f, 0.75f, 0.75f), cropped())
    }

    @Test
    fun `a finger inside the frame moves it`() {
        show(PhotoEdit(crop = MIDDLE))

        canvas("Crop, Free, 25% of the photo").performTouchInput {
            val photo = photo()
            swipe(photo.center, photo.center + Offset(photo.width / 8f, 0f))
        }

        assertFrame(CropRect(0.375f, 0.25f, 0.875f, 0.75f), cropped())
    }

    @Test
    fun `a finger that takes a corner while the frame springs to a small one resizes it`() {
        var edit by mutableStateOf(PhotoEdit())
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val state = PhotoEditorUiState(edit = edit, sourceAspect = WIDE)
                PhotoEditorCanvas(state, previewEditorPhoto(), onEvent = { events += it }, Modifier.fillMaxSize())
            }
        }
        composeRule.mainClock.autoAdvance = false

        repeat(SPRING_FRAMES) { frames ->
            Snapshot.withMutableSnapshot { edit = PhotoEdit() }
            composeRule.mainClock.advanceTimeBy(SETTLED)
            Snapshot.withMutableSnapshot { edit = PhotoEdit(crop = CropRect(0f, 0f, 0.04f, 0.1f)) }
            repeat(frames) { composeRule.mainClock.advanceTimeByFrame() }
            events.clear()
            composeRule.onRoot().performTouchInput {
                val photo = photo(WIDE)
                down(photo.topLeft)
                repeat(STEPS) { moveBy(Offset(photo.width / 4f / STEPS, photo.height / 4f / STEPS)) }
                up()
            }
            composeRule.mainClock.advanceTimeByFrame()

            val frame = cropped()
            assertTrue("After $frames frames: $frame", frame.width * WIDE > SMALLEST && frame.height > SMALLEST)
        }
    }

    @Test
    fun `a finger outside the frame and its handles does nothing`() {
        show(PhotoEdit(crop = MIDDLE))

        canvas("Crop, Free, 25% of the photo").performTouchInput {
            val photo = photo()
            val corner = photo.topLeft + Offset(photo.width / 20f, photo.height / 20f)
            swipe(corner, corner + Offset(photo.width / 20f, 0f))
        }

        assertEquals(emptyList<PhotoEditorEvent>(), events)
    }

    @Test
    fun `a second finger ends the drag where it was, and the pinch takes over`() {
        show(PhotoEdit(crop = MIDDLE))

        canvas("Crop, Free, 25% of the photo").performTouchInput {
            val photo = photo()
            down(0, photo.center)
            repeat(STEPS) { moveTo(0, photo.center + Offset(photo.width / 8f * (it + 1) / STEPS, 0f)) }
            down(1, photo.center - Offset(0f, photo.height / 4f))
            repeat(STEPS) {
                val apart = photo.height / 4f * (it + 1) / STEPS
                moveTo(0, photo.center + Offset(photo.width / 8f, apart))
                moveTo(1, photo.center - Offset(0f, photo.height / 4f + apart))
            }
            up(0)
            up(1)
        }

        assertFrame(CropRect(0.375f, 0.25f, 0.875f, 0.75f), cropped())
    }

    @Test
    fun `screen readers move the frame each way and make it larger and smaller`() {
        show(PhotoEdit(crop = MIDDLE))
        val step = CropFrame.MOVE_STEP
        val larger = 0.25f * CropFrame.SCALE_STEP
        val smaller = 0.25f / CropFrame.SCALE_STEP
        val expected =
            mapOf(
                "Move left" to CropRect(0.25f - step, 0.25f, 0.75f - step, 0.75f),
                "Move right" to CropRect(0.25f + step, 0.25f, 0.75f + step, 0.75f),
                "Move up" to CropRect(0.25f, 0.25f - step, 0.75f, 0.75f - step),
                "Move down" to CropRect(0.25f, 0.25f + step, 0.75f, 0.75f + step),
                "Larger" to CropRect(0.5f - larger, 0.5f - larger, 0.5f + larger, 0.5f + larger),
                "Smaller" to CropRect(0.5f - smaller, 0.5f - smaller, 0.5f + smaller, 0.5f + smaller),
            )

        val actions = canvas("Crop, Free, 25% of the photo").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(expected.keys.toList() + listOf("Zoom in", "Zoom out"), actions.map { it.label })
        expected.forEach { (label, frame) ->
            events.clear()
            actions.single { it.label == label }.action()
            assertFrame(frame, cropped())
        }
    }

    @Test
    fun `screen readers hear the ratio, turned by Portrait, and how much the frame keeps`() {
        show(PhotoEdit(crop = CropRect(0f, 0f, 0.5f, 0.8f)), ratio = CropRatio.ThreeTwo, portrait = true)
        canvas("Crop, 2 : 3, 40% of the photo").fetchSemanticsNode()
    }

    @Test
    fun `the canvas moves to a new frame on a spring`() {
        val follow = follow()
        composeRule.mainClock.autoAdvance = false

        Snapshot.withMutableSnapshot { follow.edit = PhotoEdit(crop = MIDDLE) }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertNotEquals(MIDDLE.toRect(), follow.canvas.frame.value)
        composeRule.mainClock.advanceTimeBy(SETTLED)

        assertEquals(MIDDLE.toRect(), follow.canvas.frame.value)
    }

    @Test
    fun `a turn or a flip plays out from where the photo was, with the frame and the zoom at once`() {
        val follow = follow()
        Snapshot.withMutableSnapshot { follow.canvas.view = Viewport(zoom = 2f) }
        composeRule.mainClock.autoAdvance = false

        val turned = PhotoEdit(crop = MIDDLE).turnedCounterClockwise()
        Snapshot.withMutableSnapshot { follow.edit = turned }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(CropFrame.shown(turned).toRect(), follow.canvas.frame.value)
        assertEquals(Viewport(), follow.canvas.view)
        assertEquals("Turning from a quarter turn", 90f, follow.canvas.turn.value, QUARTER_SPRING)
        composeRule.mainClock.advanceTimeBy(SETTLED)
        assertEquals(0f, follow.canvas.turn.value, TOLERANCE)

        Snapshot.withMutableSnapshot { follow.edit = turned.mirrored() }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(-1f, follow.canvas.mirror.value, MIRROR_SPRING)
        composeRule.mainClock.advanceTimeBy(SETTLED)
        assertEquals(1f, follow.canvas.mirror.value, TOLERANCE)
    }

    @Test
    fun `the change to drawing hides the frame on a spring`() {
        val follow = follow()

        Snapshot.withMutableSnapshot { follow.cropping = false }
        composeRule.waitForIdle()

        assertEquals(0f, follow.canvas.cropShown.value, TOLERANCE)
    }

    private fun show(
        edit: PhotoEdit,
        ratio: CropRatio = CropRatio.Free,
        portrait: Boolean = false,
    ) {
        val state = PhotoEditorUiState(edit = edit, ratio = ratio, portrait = portrait, sourceAspect = ASPECT)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PhotoEditorCanvas(state, previewEditorPhoto(), onEvent = { events += it }, Modifier.fillMaxSize())
            }
        }
    }

    /** The canvas state of an editor whose [Followed.edit] and [Followed.cropping] the test changes. */
    private fun follow(): Followed {
        val follow = Followed()
        composeRule.setContent {
            val layer = rememberGraphicsLayer()
            val canvas = remember { CanvasState(Rect(0f, 0f, 1f, 1f), cropping = true, StrokeLayer(layer)) }
            follow.canvas = canvas
            PingogramTheme(
                dynamicColor = false,
            ) { canvas.Follow(follow.edit, follow.cropping, rememberCoroutineScope()) }
        }
        composeRule.waitForIdle()
        return follow
    }

    private class Followed {
        var edit by mutableStateOf(PhotoEdit())
        var cropping by mutableStateOf(true)
        lateinit var canvas: CanvasState
    }

    private fun canvas(description: String) = composeRule.onNodeWithContentDescription(description)

    /** The one frame the canvas sent. */
    private fun cropped(): CropRect = events.filterIsInstance<PhotoEditorEvent.Cropped>().single().frame

    /** Where the whole 4 : 3 photo shows while cropping: fitted within the canvas's margin. */
    private fun TouchInjectionScope.photo(aspect: Float = ASPECT): Rect =
        Fitting(Size(width.toFloat(), height.toFloat()), MARGIN.dp.toPx()).fit(aspect)

    private fun assertFrame(
        expected: CropRect,
        actual: CropRect,
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE)
        assertEquals(expected.top, actual.top, TOLERANCE)
        assertEquals(expected.right, actual.right, TOLERANCE)
        assertEquals(expected.bottom, actual.bottom, TOLERANCE)
    }

    private companion object {
        const val ASPECT = 4f / 3f
        const val TOLERANCE = 0.005f
        const val STEPS = 8

        /** A photo so wide that a small frame is less wide than a spring from the whole photo swings past it. */
        const val WIDE = 3f

        /** Past the first swing of the motion scheme's fast spring. */
        const val SPRING_FRAMES = 16

        /** The least side of a frame, a tenth of the photo's height, less some rounding. */
        const val SMALLEST = 0.099f

        /** Half the minimum touch target: the canvas's margin around the photo. */
        const val MARGIN = 24

        /** Long enough for any of the motion scheme's springs to come to rest, in milliseconds. */
        const val SETTLED = 2_000L

        /** How far a spring may have moved in its first frame. */
        const val QUARTER_SPRING = 10f
        const val MIRROR_SPRING = 0.2f

        /** The middle quarter of the photo. */
        val MIDDLE = CropRect(0.25f, 0.25f, 0.75f, 0.75f)
    }
}
