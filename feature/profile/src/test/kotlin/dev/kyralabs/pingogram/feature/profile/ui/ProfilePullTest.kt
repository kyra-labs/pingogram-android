package dev.kyralabs.pingogram.feature.profile.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.ui.component.PaneAsWindow
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.feature.profile.ui.preview.ProfilePreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pulling a profile down at its top with a finger on the page ([HeaderPicturePull]): the picture grows to the page's
 * width and takes the page along, a tap opens it from there, and scrolling up takes it back before the page scrolls.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ProfilePullTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val pictures = HeaderPictures { _, side -> createBitmap(side, side) }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val flight = MediaFlight()
    private val opened = mutableListOf<Pair<Long, MediaFlightPlace>>()
    private lateinit var gridState: LazyGridState
    private var isCovered by mutableStateOf(false)
    private val screen =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }

    @Test
    fun `the picture opens as wide as the page and takes the rows along`() {
        show()
        val rest = bounds(picture)
        val row = bounds(row)
        val way = page.width - rest.bottom

        grid.drag(way * 0.6f)
        assertEquals(rest.bottom + way * 0.6f, bounds(picture).bottom, 1f)
        assertEquals(row.top + way * 0.6f, bounds(this.row).top, 1f)
        grid.letGo()

        assertEquals(Rect(Offset.Zero, Size(page.width, page.width)), bounds(picture))
        assertEquals(row.translate(0f, way), bounds(this.row))
    }

    @Test
    fun `a drag on the picture itself opens it too`() {
        show()

        picture.drag((page.width - bounds(picture).bottom) * 0.6f)
        picture.letGo()

        assertEquals(page.width, bounds(picture).width)
        assertEquals(emptyList<Any>(), opened)
    }

    @Test
    fun `scrolling up takes the picture back before anything scrolls, and only the rest of the drag scrolls`() {
        show()
        val rest = bounds(picture)
        val row = bounds(row)
        val way = page.width - rest.bottom
        open()

        grid.drag(-way * 0.5f)
        assertEquals(row.top + way * 0.5f, bounds(this.row).top, 1f)
        grid.moveOn(-way * 0.5f)
        assertEquals(rest, bounds(picture))
        assertEquals(row, bounds(this.row))
        assertEquals(0, gridState.firstVisibleItemScrollOffset)

        grid.moveOn(-SCROLLED)
        assertEquals(row.top - SCROLLED, bounds(this.row).top, 1f)
        grid.letGo()
    }

    @Test
    fun `the wide picture opens its photo, also beside the bar's buttons, and is where that lands`() {
        show()
        open()

        picture.performTouchInput { click() }
        picture.performTouchInput { click(topCenter + Offset(0f, 1f)) }

        assertEquals(List(2) { 1L to MediaFlightPlace.ProfileHeader }, opened)
        val key = MediaFlightKey(ProfilePreviewData.content.header.userId, 1, MediaFlightPlace.ProfileHeader)
        val origin = checkNotNull(flight.origin(key))
        assertEquals(picture.fetchSemanticsNode().boundsInWindow, origin.visible)
        val corners = origin.corners
        assertEquals(listOf(0f, 0f), listOf(corners.topLeft, corners.topRight))
        assertTrue("$corners", corners.bottomLeft > 0f && corners.bottomLeft == corners.bottomRight)
    }

    @Test
    fun `nothing composes again for the frames of a pull, but once for the status bar's icons`() {
        val counter = RecompositionCounter()
        show()
        val way = page.width - bounds(picture).bottom
        grid.drag(way * 0.1f)
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.mainClock.autoAdvance = false
        counter.start()

        repeat(FRAMES) {
            grid.performTouchInput { moveBy(Offset(0f, way * 0.8f / FRAMES)) }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        }

        assertEquals(listOf("LightStatusIcons"), counter.recomposedOwnFunctions.map { it.substringAfterLast('.') })
    }

    @Test
    fun `as wide as the window it has light icons in the status bar, and the theme's once it closes`() {
        val bars = statusBar()
        show()

        open()
        assertFalse(bars.isAppearanceLightStatusBars)

        grid.drag(-page.width)
        grid.letGo()
        assertTrue(bars.isAppearanceLightStatusBars)
    }

    @Test
    @Config(qualifiers = EXPANDED)
    fun `in a pane beside a chat the status bar keeps its icons`() {
        val bars = statusBar()
        show(width = 412.dp)

        open()

        assertTrue(bars.isAppearanceLightStatusBars)
    }

    @Test
    fun `a viewer over the page finds the theme's icons, keeps its own, and the page has light ones after it`() {
        val bars = statusBar()
        show()
        open()

        composeRule.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.STARTED }
        assertTrue(bars.isAppearanceLightStatusBars)
        composeRule.runOnUiThread { bars.isAppearanceLightStatusBars = false }
        isCovered = true
        composeRule.waitForIdle()
        assertFalse(bars.isAppearanceLightStatusBars)

        composeRule.runOnUiThread {
            screen.lifecycle.currentState = Lifecycle.State.RESUMED
            bars.isAppearanceLightStatusBars = true
            isCovered = false
        }
        composeRule.waitForIdle()
        assertFalse(bars.isAppearanceLightStatusBars)
    }

    @Test
    fun `a photo the user's list leaves out is as sharp at the page's width as one of the list`() {
        val large = PhotoSize("d", LARGE, LARGE, FileRef(LARGE_FILE, 0))
        show(photos = ProfilePhotos(unlisted = ProfilePhotoItem(1, Photo(persistentListOf(large), null))))

        open()

        assertEquals(page.width.toInt(), pictures.asked[LARGE_FILE])
    }

    @Test
    fun `another photo's sizes are not the header's`() {
        val large = PhotoSize("d", LARGE, LARGE, FileRef(LARGE_FILE, 0))
        show(photos = ProfilePhotos(unlisted = ProfilePhotoItem(2, Photo(persistentListOf(large), null))))

        open()

        assertEquals(null, pictures.asked[LARGE_FILE])
        assertEquals(page.width.toInt(), pictures.asked[HeaderPictures.BIG])
    }

    @Test
    fun `a viewer whose photo flies home leaves the page its light icons, and closing the picture the theme's`() {
        val bars = statusBar()
        show()
        open()
        val key = MediaFlightKey(ProfilePreviewData.content.header.userId, 1, MediaFlightPlace.ProfileHeader)

        // The photo leaves for the viewer, which finds the theme's icons and sets its own.
        composeRule.runOnUiThread {
            flight.away = key
            isCovered = true
        }
        composeRule.waitForIdle()
        assertTrue(bars.isAppearanceLightStatusBars)
        composeRule.runOnUiThread { bars.isAppearanceLightStatusBars = false }

        // On its way back the flight's scrim goes first: the page is uncovered under a viewer that is still there.
        isCovered = false
        composeRule.waitForIdle()
        // Then the photo lands, and the viewer puts back what it found as it goes.
        composeRule.runOnUiThread {
            bars.isAppearanceLightStatusBars = true
            flight.away = null
        }
        composeRule.waitForIdle()
        assertFalse(bars.isAppearanceLightStatusBars)

        grid.drag(-page.width)
        grid.letGo()
        assertTrue(bars.isAppearanceLightStatusBars)
    }

    /** The status bar with a light theme's dark icons. */
    private fun statusBar(): WindowInsetsControllerCompat {
        val window = composeRule.activity.window
        return WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = true }
    }

    private val grid get() = composeRule.onNodeWithTag(PROFILE_GRID_TEST_TAG)
    private val picture get() = composeRule.onNodeWithContentDescription("Profile photo of Ada Lovelace")
    private val row get() = composeRule.onNodeWithText("Message")
    private val page get() = bounds(grid)

    private fun bounds(node: SemanticsNodeInteraction): Rect = node.fetchSemanticsNode().boundsInRoot

    private fun show(
        width: Dp = Dp.Infinity,
        photos: ProfilePhotos = ProfilePreviewData.content.photos,
    ) {
        pictures.small.complete(Unit)
        pictures.big.complete(Unit)
        val content = ProfilePreviewData.content
        val state = content.copy(header = content.header.copy(photo = pictures.photo.copy(id = 1)), photos = photos)
        composeRule.runOnUiThread { screen.lifecycle.currentState = Lifecycle.State.RESUMED }
        composeRule.setContent {
            gridState = rememberLazyGridState()
            ScreenshotTheme(ScreenshotVariant.Light) {
                CompositionLocalProvider(
                    LocalMediaFlight provides flight,
                    LocalLifecycleOwner provides screen,
                    LocalAnimationsPaused provides { isCovered },
                ) {
                    PaneAsWindow(Modifier.widthIn(max = width)) {
                        ProfileScreen(
                            state = state,
                            media = ProfilePreviewData.media,
                            onEvent = {},
                            onMediaEvent = {},
                            onBack = {},
                            mediaActions = SharedMediaActions({ _, _ -> }, { _, _ -> }, {}),
                            gridState = gridState,
                            onOpenPhoto = { id, place -> opened += id to place },
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun open() {
        grid.drag((page.width - bounds(picture).bottom) * 0.6f)
        grid.letGo()
        assertEquals(page.width, bounds(picture).width)
    }

    /** A finger comes down and moves by [pixels], after what it takes to become a drag. */
    private fun SemanticsNodeInteraction.drag(pixels: Float) {
        performTouchInput {
            down(center)
            moveBy(Offset(0f, if (pixels > 0f) viewConfiguration.touchSlop else -viewConfiguration.touchSlop))
        }
        moveOn(pixels)
    }

    private fun SemanticsNodeInteraction.moveOn(pixels: Float) {
        performTouchInput { repeat(STEPS) { moveBy(Offset(0f, pixels / STEPS)) } }
        composeRule.waitForIdle()
    }

    /** Lifts the finger after it has rested, so it throws nothing. */
    private fun SemanticsNodeInteraction.letGo() {
        performTouchInput {
            advanceEventTime(500)
            up()
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val STEPS = 5
        const val FRAMES = 20
        const val SCROLLED = 30f
        const val LARGE = 1280
        const val LARGE_FILE = 9
    }
}
