package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.feature.media.ui.region.LOW_RAM_REGION_BUDGET
import dev.kyralabs.pingogram.feature.media.ui.region.REGION_BUDGET
import dev.kyralabs.pingogram.feature.media.ui.region.SteppedDispatcher
import dev.kyralabs.pingogram.feature.media.ui.region.encoded
import dev.kyralabs.pingogram.feature.media.ui.region.picture
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomBounds
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import dev.kyralabs.pingogram.feature.media.ui.zoom.fittedSize
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import androidx.compose.ui.graphics.Color as ComposeColor

/** The regions of a zoomed page's picture file: when they are decoded, what shows meanwhile, and when they go. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageRegionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val decoding = SteppedDispatcher()
    private val zoom = ZoomState()
    private var regions: PageRegions? = null
    private var page by mutableStateOf(IntSize(PAGE_WIDTH, PAGE_HEIGHT))
    private var files by mutableStateOf(persistentMapOf<Int, FileState>())

    /** Black and white stripes, 4 pixels wide: any smaller copy stretched back loses them. */
    private val stripes by lazy {
        picture(WIDTH, HEIGHT) { x, _ -> if (x / STRIPE % 2 == 0) Color.BLACK else Color.WHITE }
    }

    private fun file(
        name: String,
        bytes: ByteArray,
    ): File = folder.newFile(name).apply { writeBytes(bytes) }

    private fun download(file: File) {
        files = persistentMapOf(FILE_PICTURE_ID to onDevice(file))
    }

    /** An opaque PNG, as a screenshot is: one with an alpha channel is decoded at four bytes a pixel anyway. */
    private fun stripesPng() = stripes.apply { setHasAlpha(false) }.encoded(Bitmap.CompressFormat.PNG)

    private fun downloadStripes() = download(file("tall.png", stripesPng()))

    /** The page, its picture at rest one flat colour, so that whatever else shows came from the regions. */
    private fun showPage(
        media: ViewerMedia.Image = filePicture(),
        shape: IntSize = SHAPE,
    ) {
        // In the file's shape: a picture at rest shown in another one gets no regions.
        val atRest = createBitmap(shape.width, shape.height).apply { eraseColor(AT_REST) }
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                Box(Modifier.requiredSize(PAGE_WIDTH.dp(), PAGE_HEIGHT.dp()).background(Behind)) {
                    ZoomablePage(media, files, zoom, decoding, atRest)
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** [rememberPageRegions] and [RegionLayer] alone, keeping what they give in [regions]. */
    private fun showLayer(lowRam: Boolean = false) {
        composeRule.setContent {
            CompositionLocalProvider(LocalRegionReads provides decoding, LocalLowRamDevice provides lowRam) {
                Layer()
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun Layer() {
        val container = page.toSize()
        val bounds = ZoomBounds(container, fittedSize(WIDTH, HEIGHT, container), IntSize(WIDTH, HEIGHT))
        SideEffect { zoom.bounds = bounds }
        val opened = rememberPageRegions(filePicture(), files, zoom, null, bounds)
        SideEffect { regions = opened }
        val size = with(LocalDensity.current) { Size(bounds.content.width, bounds.content.height).toDpSize() }
        Box(Modifier.requiredSize(size)) { RegionLayer(opened, bounds, PictureAlpha()) }
    }

    @Composable
    private fun Int.dp() = with(LocalDensity.current) { toDp() }

    private fun frames(count: Int = SETTLING) {
        repeat(count) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.waitForIdle()
    }

    /** Runs the reads queued and says how many tasks there were. */
    private fun read(): Int {
        var ran = 0
        while (decoding.step()) ran++
        composeRule.waitForIdle()
        return ran
    }

    /** Frames and reads until the zoomed view has all it asks for. */
    private fun settle() {
        var rounds = 0
        do {
            frames()
            check(rounds++ < MOST_ROUNDS) { "never settled" }
        } while (read() > 0)
    }

    /** Zoomed in to fill the page's width, around its middle. */
    private fun zoomIn() {
        composeRule.runOnIdle {
            val bounds = requireNotNull(zoom.bounds)
            zoom.transform(Offset.Zero, bounds.doubleTapScale, Offset.Zero)
        }
        composeRule.waitForIdle()
    }

    private fun zoomOut() {
        composeRule.runOnIdle { zoom.reset() }
        frames()
    }

    /** The colours of one row of the screen, a quarter of the way down the page. */
    private fun row(): IntArray {
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        return IntArray(bitmap.width) { bitmap.getPixel(it, bitmap.height / 4) }
    }

    /** How many times a row turns from dark to light or back. */
    private fun IntArray.edges(): Int = toList().zipWithNext().count { (a, b) -> (a.isDark()) != (b.isDark()) }

    private fun Int.isDark() = Color.green(this) < HALF_GREEN

    private fun assertStripes(row: IntArray) {
        assertTrue("${row.edges()} edges", row.edges() > WIDTH / STRIPE / 2)
        assertTrue(row.any { it == Color.BLACK })
        assertTrue(row.any { it == Color.WHITE })
    }

    private fun assertAtRest(row: IntArray) {
        val middle = row.copyOfRange(row.size / 3, row.size * 2 / 3)
        assertTrue(Integer.toHexString(middle.first()), middle.all { it == AT_REST })
    }

    private fun shownConfigs() =
        requireNotNull(regions?.tiles)
            .shown.values
            .map { it.asAndroidBitmap().config }

    private fun held() =
        regions
            ?.tiles
            ?.shown
            ?.keys
            ?.toSet()
            .orEmpty()

    @Test
    fun `a fitted file picture opens nothing and shows its picture at rest`() {
        downloadStripes()
        showPage()
        frames()

        assertEquals(0, read())
        assertAtRest(row())
    }

    @Test
    fun `a photo sent as a photo opens nothing at rest`() {
        val photo = MediaFixtures.photoContent(1).toViewerMedia() as ViewerMedia.Image
        val file = file("photo.png", stripesPng())
        files = persistentMapOf(photo.fileId to onDevice(file))
        showPage(photo)
        frames()

        assertEquals(0, read())
    }

    @Test
    fun `zoomed in and settled, the page shows the picture's own pixels`() {
        downloadStripes()
        showPage()
        zoomIn()

        settle()

        assertStripes(row())
    }

    @Test
    fun `the picture at rest shows in every frame while the regions load`() {
        downloadStripes()
        showPage()
        zoomIn()
        composeRule.mainClock.autoAdvance = false
        frames(1)
        assertAtRest(row())

        var reads = 0
        while (reads < MOST_ROUNDS) {
            frames(1)
            val seen = row()
            // The fitted box is whole pixels, so zoomed it may end a pixel short of the screen.
            val inside = seen.copyOfRange(EDGE, seen.size - EDGE)
            assertTrue("a hole after $reads frames", inside.all { it.isPictureColour() })
            if (seen.edges() > WIDTH / STRIPE / 2) break
            decoding.step()
            reads++
        }

        assertStripes(row())
    }

    /**
     * A region's black, white or grey, the picture at rest's red, or a blend of the two at a square's edge: not the
     * green behind the page, nor the lavender of the placeholder under the picture.
     */
    private fun Int.isPictureColour(): Boolean {
        val red = Color.red(this)
        val green = Color.green(this)
        return (red == green && green == Color.blue(this)) || red - green > TINT
    }

    @Test
    fun `no square is started while the zoom moves, and two frames after it rests the new view is`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()
        val before = held()
        composeRule.mainClock.autoAdvance = false

        repeat(MOVES) { move ->
            composeRule.runOnUiThread { zoom.transform(Offset.Zero, 1f, Offset(0f, -STEP)) }
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals("a read while moving, at move $move", 0, read())
        }
        assertEquals(before, held())

        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("a read one frame after it stopped", 0, read())
        frames()

        assertTrue("nothing read once at rest", read() > 0)
        assertFalse("no new square", before.containsAll(held()))
    }

    @Test
    fun `a part that leaves the view while the zoom moves is not started`() {
        downloadStripes()
        showLayer()
        zoomIn()
        read()
        frames()
        composeRule.mainClock.autoAdvance = false

        // To the picture's top before the middle's reads ran, and still moving.
        repeat(MOVES) {
            composeRule.runOnUiThread { zoom.transform(Offset.Zero, 1f, Offset(0f, FAR)) }
            composeRule.mainClock.advanceTimeByFrame()
        }

        // Each read's result is handed over before the next could start.
        var reads = 0
        do {
            val ran = read()
            reads += ran
        } while (ran > 0)
        // Of the middle's three reads: the one under way, and the rows the view at the top still shows.
        assertEquals("a part that left the view was read", 2, reads)
    }

    @Test
    fun `turned to landscape while zoomed, the squares are let go and the new view is decoded`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()
        val upright = requireNotNull(regions)
        assertTrue(held().isNotEmpty())

        page = IntSize(PAGE_HEIGHT, PAGE_WIDTH)
        composeRule.waitForIdle()

        assertTrue("still zoomed", zoom.isZoomed)
        assertNull("the upright page's squares are held", upright.tiles)
        assertNotSame(upright, regions)
        settle()
        assertTrue("nothing decoded for the turned page", held().isNotEmpty())
    }

    @Test
    fun `after squares were dropped and recycled the page draws the new view without an error`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()
        val first = requireNotNull(regions?.tiles).shown.values.map { it.asAndroidBitmap() }

        composeRule.runOnIdle { zoom.transform(Offset.Zero, 1f, Offset(0f, FAR)) }
        settle()

        assertTrue("no square of the first view was let go", first.any { it.isRecycled })
        assertStripes(row())
        zoomOut()
        assertTrue(first.all { it.isRecycled })
        // Drawn once more with every square gone.
        row()
    }

    @Test
    fun `fitted again, the squares are let go, and a later zoom decodes them again`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()
        val first = requireNotNull(regions)
        assertTrue(held().isNotEmpty())

        zoomOut()

        assertNull(regions)
        assertNull(first.tiles)

        zoomIn()
        settle()

        assertTrue(regions !== first)
        assertTrue(held().isNotEmpty())
    }

    @Test
    fun `while the file is being opened the page does not decode its whole picture sharper`() {
        downloadStripes()
        showLayer()
        zoomIn()

        val opening = requireNotNull(regions)
        assertNull(opening.tiles)
        assertFalse(opening.sharpensWhole(true))

        settle()

        assertNotNull(opening.tiles)
        assertFalse(opening.sharpensWhole(true))
    }

    @Test
    fun `without regions a zoomed page decodes its whole picture sharper`() {
        val none: PageRegions? = null

        assertTrue(none.sharpensWhole(true))
        assertFalse(none.sharpensWhole(false))
    }

    private fun assertNoRegions(file: File) {
        download(file)
        showLayer()
        zoomIn()

        settle()

        val opened = requireNotNull(regions)
        assertTrue("not marked unavailable", opened.unavailable)
        assertNull(opened.tiles)
        assertTrue(opened.sharpensWhole(true))
        assertFalse(opened.sharpensWhole(false))
    }

    @Test
    fun `a GIF gives no regions`() = assertNoRegions(file("dot.gif", GIF))

    @Test
    fun `a BMP gives no regions`() = assertNoRegions(file("tall.bmp", bmp(WIDTH / 10, HEIGHT / 10)))

    @Test
    fun `a zoomed GIF keeps showing its picture at rest`() {
        download(file("dot.gif", GIF))
        showPage(shape = IntSize(4, 4))
        zoomIn()

        settle()

        assertAtRest(row())
    }

    @Test
    fun `a damaged file does not crash and keeps showing the picture at rest`() {
        // The header gives the size; the pixels are cut off right after it.
        download(file("cut.png", stripesPng().copyOf(PNG_HEADER)))
        showPage()
        zoomIn()

        settle()

        assertAtRest(row())
    }

    @Test
    fun `on a usual phone the regions take four bytes a pixel within 32 MB`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()

        assertEquals(REGION_BUDGET, regions?.budget)
        assertEquals(Bitmap.Config.ARGB_8888, regions?.config)
        assertTrue(shownConfigs().all { it == Bitmap.Config.ARGB_8888 })
    }

    @Test
    fun `on a low-RAM phone the regions are RGB_565 within 12 MB`() {
        downloadStripes()
        showLayer(lowRam = true)
        zoomIn()
        settle()

        assertEquals(LOW_RAM_REGION_BUDGET, regions?.budget)
        assertEquals(Bitmap.Config.RGB_565, regions?.config)
        assertTrue(shownConfigs().isNotEmpty())
        assertTrue("${shownConfigs()}", shownConfigs().all { it == Bitmap.Config.RGB_565 })
    }

    @Test
    fun `memory trimmed once the screens are out of sight clears the squares, a lower level does not`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()
        val before = held()
        val application = RuntimeEnvironment.getApplication()

        @Suppress("DEPRECATION") // The levels below UI_HIDDEN are no longer sent from Android 14, still to older ones.
        composeRule.runOnIdle { application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) }
        assertEquals(before, held())

        composeRule.runOnIdle { application.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) }

        assertTrue(held().isEmpty())
    }

    @Test
    fun `squares let go while out of sight are decoded again on coming back`() {
        downloadStripes()
        showLayer()
        zoomIn()
        settle()
        val before = held()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.runOnIdle { requireNotNull(regions).onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) }
        assertTrue(held().isEmpty())

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle()

        assertEquals(before, held())
    }

    /** An uncompressed 24-bit BMP, which `Bitmap.compress` cannot write. */
    private fun bmp(
        width: Int,
        height: Int,
    ): ByteArray {
        val data = (width * 3 + 3) / 4 * 4 * height
        return ByteBuffer
            .allocate(BMP_HEADER + data)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put('B'.code.toByte())
            .put('M'.code.toByte())
            .putInt(BMP_HEADER + data)
            .putInt(0)
            .putInt(BMP_HEADER)
            .putInt(BMP_INFO)
            .putInt(width)
            .putInt(height)
            .putShort(1)
            .putShort(BMP_BITS)
            .array()
    }

    private companion object {
        const val PAGE_WIDTH = 1080
        const val PAGE_HEIGHT = 2340
        const val WIDTH = 1080
        const val HEIGHT = 6000

        /** A small picture of [WIDTH] × [HEIGHT]'s shape. */
        val SHAPE = IntSize(9, 50)
        const val STRIPE = 4
        const val HALF_GREEN = 128
        const val TINT = 20
        const val EDGE = 2
        val Behind = ComposeColor.Green
        const val SETTLING = 6
        const val MOST_ROUNDS = 60
        const val MOVES = 8
        const val STEP = 200f
        const val FAR = 2_000f
        const val PNG_HEADER = 60
        const val BMP_HEADER = 54
        const val BMP_INFO = 40
        const val BMP_BITS: Short = 24
        val AT_REST = 0xFFE53935.toInt()

        /** A GIF of one pixel. */
        val GIF =
            "47494638396101000100800000000000ffffff21f90400000000002c00000000010001000002024401003b"
                .chunked(2)
                .map { it.toInt(16).toByte() }
                .toByteArray()
    }
}
