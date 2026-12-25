package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.ui.geometry.Offset
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PixelSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.min
import kotlin.random.Random

/**
 * The crop frame as shown: the same place as the domain's matrix puts the crop for every turn and flip, and back;
 * free and fixed-ratio handles, moving, fitting a ratio and growing, always on the photo, at least the least size and
 * within 20 : 1.
 */
class CropFrameTest {
    @Test
    fun `the frame is shown where the photo's matrix puts the crop, for every turn with and without flip`() {
        val source = PixelSize(800, 600)
        for (turns in 0..3) {
            for (flipped in listOf(false, true)) {
                val edit = PhotoEdit(crop = CROP, quarterTurns = turns, flipped = flipped)
                val full = PhotoEdit(quarterTurns = turns, flipped = flipped)
                val matrix = full.matrix(source, maxSide = 800)
                val shown = full.outputSize(source, maxSide = 800)
                val corners = listOf(CROP.left to CROP.top, CROP.right to CROP.bottom)
                val xs = corners.map { (x, y) -> matrix.mapX(x * source.width, y * source.height) / shown.width }
                val ys = corners.map { (x, y) -> matrix.mapY(x * source.width, y * source.height) / shown.height }
                val expected = CropRect(xs.min(), ys.min(), xs.max(), ys.max())

                assertCrop(expected, CropFrame.shown(edit), "turns $turns, flipped $flipped")
                assertCrop(CROP, CropFrame.showing(edit, CropFrame.shown(edit)).crop, "back, turns $turns, $flipped")
            }
        }
    }

    @Test
    fun `a sideways photo shows the other way round`() {
        assertEquals(0.75f, CropFrame.shownAspect(4f / 3f, PhotoEdit(quarterTurns = 1)), TOLERANCE)
        assertEquals(4f / 3f, CropFrame.shownAspect(4f / 3f, PhotoEdit(quarterTurns = 2, flipped = true)), TOLERANCE)
    }

    @Test
    fun `without a ratio a handle moves its sides, and stays on the photo`() {
        val frame = CropRect(0.2f, 0.2f, 0.6f, 0.6f)

        assertCrop(
            CropRect(0.2f, 0.2f, 0.7f, 0.7f),
            CropFrame.resized(frame, CropHandle.BottomRight, Offset(0.1f, 0.1f), aspect = 1f, ratio = null),
        )
        assertCrop(
            CropRect(0f, 0f, 0.6f, 0.6f),
            CropFrame.resized(frame, CropHandle.TopLeft, Offset(-1f, -1f), aspect = 1f, ratio = null),
        )
        assertCrop(
            CropRect(0.2f, 0.1f, 0.6f, 0.6f),
            CropFrame.resized(frame, CropHandle.Top, Offset(0.5f, -0.1f), aspect = 1f, ratio = null),
        )
    }

    @Test
    fun `no frame gets smaller than a tenth of the photo's shorter side`() {
        val frame = CropRect(0.2f, 0.2f, 0.6f, 0.6f)

        assertCrop(
            CropRect(0.2f, 0.2f, 0.3f, 0.6f),
            CropFrame.resized(frame, CropHandle.Right, Offset(-1f, 0f), aspect = 1f, ratio = null),
        )
        // On a photo twice as wide as tall, a tenth of its height is a twentieth of its width.
        assertCrop(
            CropRect(0.2f, 0.2f, 0.25f, 0.3f),
            CropFrame.resized(frame, CropHandle.BottomRight, Offset(-1f, -1f), aspect = 2f, ratio = null),
        )
    }

    @Test
    fun `no frame gets wider or taller than 20 to 1`() {
        // A photo four times as wide as tall: its full width is 20 times a fifth of its height, and the least side is a
        // tenth of its height, a fortieth of its width.
        val flat = CropFrame.resized(CropRect.FULL, CropHandle.Top, Offset(0f, 0.9f), aspect = 4f, ratio = null)
        assertCrop(CropRect(0f, 0.8f, 1f, 1f), flat)

        val narrow = CropFrame.resized(flat, CropHandle.Left, Offset(-1f, 0f), aspect = 4f, ratio = null)
        assertCrop(flat, narrow)
        val thin = CropFrame.resized(flat, CropHandle.Right, Offset(-1f, 0f), aspect = 4f, ratio = null)
        assertCrop(CropRect(0f, 0.8f, 0.025f, 1f), thin)
    }

    @Test
    fun `with a ratio a corner keeps it about the opposite corner, and the edges stay`() {
        val frame = CropRect(0.2f, 0.2f, 0.6f, 0.6f)

        assertCrop(
            CropRect(0.2f, 0.2f, 0.8f, 0.8f),
            CropFrame.resized(frame, CropHandle.BottomRight, Offset(0.2f, 0.05f), aspect = 1f, ratio = 1f),
        )
        assertCrop(
            CropRect(0f, 0f, 0.6f, 0.6f),
            CropFrame.resized(frame, CropHandle.TopLeft, Offset(-1f, -0.1f), aspect = 1f, ratio = 1f),
        )
        assertCrop(
            CropRect(0.2f, 0.2f, 1f, 1f),
            CropFrame.resized(frame, CropHandle.BottomRight, Offset(1f, 1f), aspect = 1f, ratio = 1f),
        )
        assertCrop(frame, CropFrame.resized(frame, CropHandle.Right, Offset(0.1f, 0f), aspect = 1f, ratio = 1f))
    }

    @Test
    fun `a 16 to 9 corner on a 4 to 3 photo keeps 16 to 9 in pixels`() {
        val aspect = 4f / 3f
        val frame = CropFrame.fitted(CropRect.FULL, aspect, ratio = 16f / 9f)
        val resized = CropFrame.resized(frame, CropHandle.TopLeft, Offset(0.3f, 0.3f), aspect, ratio = 16f / 9f)

        assertCrop(CropRect(0f, 0.125f, 1f, 0.875f), frame)
        assertEquals(16f / 9f, resized.width * aspect / resized.height, TOLERANCE)
        assertEquals(1f, resized.right, TOLERANCE)
        assertEquals(0.875f, resized.bottom, TOLERANCE)
    }

    @Test
    fun `a new ratio fits the largest such frame around the current one's centre, moved onto the photo`() {
        val aspect = 4f / 3f

        assertCrop(
            CropRect(0.25f, 0f, 1f, 1f),
            CropFrame.fitted(CropRect(0.8f, 0.4f, 1f, 0.6f), aspect, ratio = 1f),
        )
        assertCrop(CropRect.FULL, CropFrame.fitted(CropRect(0.1f, 0.1f, 0.3f, 0.3f), aspect, ratio = aspect))
        val free = CropRect(0.1f, 0.1f, 0.3f, 0.3f)
        assertSame(free, CropFrame.fitted(free, aspect, ratio = null))
    }

    @Test
    fun `moving stops at the photo's edges`() {
        assertCrop(
            CropRect(0f, 0.15f, 0.4f, 0.55f),
            CropFrame.moved(CropRect(0.1f, 0.1f, 0.5f, 0.5f), dx = -0.2f, dy = 0.05f),
        )
        assertCrop(
            CropRect(0.6f, 0.6f, 1f, 1f),
            CropFrame.moved(CropRect(0.1f, 0.1f, 0.5f, 0.5f), dx = 1f, dy = 1f),
        )
    }

    @Test
    fun `larger and smaller keep the centre and the ratio, between the least size and the photo`() {
        val frame = CropRect(0.4f, 0.4f, 0.6f, 0.6f)

        assertCrop(CropRect(0.3f, 0.3f, 0.7f, 0.7f), CropFrame.scaled(frame, factor = 2f, aspect = 1f))
        assertCrop(CropRect.FULL, CropFrame.scaled(frame, factor = 100f, aspect = 1f))
        assertCrop(CropRect(0.45f, 0.45f, 0.55f, 0.55f), CropFrame.scaled(frame, factor = 0.01f, aspect = 1f))
        val wide = CropFrame.scaled(CropRect(0.4f, 0.45f, 0.6f, 0.55f), factor = 10f, aspect = 1f)
        assertCrop(CropRect(0f, 0.25f, 1f, 0.75f), wide)
    }

    @Test
    fun `with every ratio many corner drags stay on the photo and keep the ratio`() =
        onEveryPhoto { random, aspect, ratio, what ->
            var frame = CropFrame.fitted(CropRect.FULL, aspect, ratio)
            repeat(DRAGS) {
                val drag = random.offset()
                frame = CropFrame.resized(frame, CORNERS.random(random), drag, aspect, ratio)
                assertKept(frame, aspect, ratio, "$what, drag $it by $drag")
            }
        }

    @Test
    fun `with every ratio many moves and changes of size stay on the photo and keep the ratio`() =
        onEveryPhoto { random, aspect, ratio, what ->
            var frame = CropFrame.fitted(CropRect.FULL, aspect, ratio)
            repeat(DRAGS) {
                val by = random.offset()
                frame = CropFrame.scaled(frame, random.nextDouble(0.5, 2.0).toFloat(), aspect)
                assertKept(frame, aspect, ratio, "$what, size $it")
                frame = CropFrame.moved(frame, by.x, by.y)
                assertKept(frame, aspect, ratio, "$what, move $it by $by")
            }
        }

    /** [check] on tall and wide photos of a camera's, a screen's and random sizes, with every ratio, wide and tall. */
    private fun onEveryPhoto(check: (random: Random, aspect: Float, ratio: Float?, what: String) -> Unit) {
        val random = Random(SEED)
        val sizes = PHOTOS + List(RANDOM_PHOTOS) { PixelSize(random.nextInt(200, 6000), random.nextInt(200, 6000)) }
        for (size in sizes + sizes.map { PixelSize(it.height, it.width) }) {
            val aspect = size.width.toFloat() / size.height
            for (choice in CropRatio.entries) {
                for (portrait in listOf(false, true)) {
                    val what = "$choice, portrait $portrait, ${size.width} x ${size.height}"
                    check(random, aspect, choice.aspect(aspect, portrait), what)
                }
            }
        }
    }

    /** A drag as fractions of the photo: mostly within it, some far past its edges. */
    private fun Random.offset(): Offset {
        val reach = if (nextInt(4) == 0) 2.0 else 0.3
        return Offset(nextDouble(-reach, reach).toFloat(), nextDouble(-reach, reach).toFloat())
    }

    /** [frame] keeps [ratio] in pixels and the least size; a [CropRect] itself refuses to be off the photo. */
    private fun assertKept(
        frame: CropRect,
        aspect: Float,
        ratio: Float?,
        what: String,
    ) {
        val width = frame.width * aspect
        val least = CropFrame.MIN_SIDE * min(aspect, 1f)
        assertTrue(min(width, frame.height) >= least * (1f - ROUNDING), "$what: $frame is too small")
        if (ratio != null) assertEquals(1f, width / frame.height / ratio, ROUNDING, "$what: $frame lost its ratio")
    }

    private fun assertCrop(
        expected: CropRect,
        actual: CropRect,
        message: String = "",
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE, "left $message")
        assertEquals(expected.top, actual.top, TOLERANCE, "top $message")
        assertEquals(expected.right, actual.right, TOLERANCE, "right $message")
        assertEquals(expected.bottom, actual.bottom, TOLERANCE, "bottom $message")
    }

    private companion object {
        const val TOLERANCE = 1e-4f
        val CROP = CropRect(0.1f, 0.2f, 0.5f, 0.9f)

        const val SEED = 29
        const val DRAGS = 300
        const val RANDOM_PHOTOS = 20

        /** How far a side may be off by rounding, as a share of it. */
        const val ROUNDING = 1e-3f
        val CORNERS = CropHandle.entries.filter { it.isCorner }
        val PHOTOS = listOf(PixelSize(4000, 3000), PixelSize(1920, 1080), PixelSize(2400, 1080), PixelSize(1000, 1000))
    }
}
