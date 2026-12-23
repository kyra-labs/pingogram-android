package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.compose.asPainter
import coil3.decode.DataSource
import coil3.request.SuccessResult
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.ThumbnailFormat
import dev.kyralabs.pingogram.core.domain.model.Video
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A neighbour whose full file is not on the device shows what is (a smaller size, a thumbnail) in every frame of the
 * swipe to it and while its file arrives, and what it shows never changes place. Told by pixels: each file decodes to
 * a color of its own, and a full file not on the device does not decode until it arrives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
@OptIn(ExperimentalCoilApi::class)
class MediaViewerUndownloadedNeighbourTest : MediaViewerFlightScene() {
    private val arrived = CompletableDeferred<Unit>()

    private var state by mutableStateOf(content(photoNeighbour()))

    /** What one frame shows of the neighbour: how far its page is from the screen's middle and its picture. */
    private data class Shown(
        val left: Float,
        val top: Int,
        val bottom: Int,
        val color: Color,
    )

    private val handler =
        AsyncImagePreviewHandler { _, request ->
            val fileId = (request.data as TdlibFileImage).fileId
            if (fileId == PHOTO_FULL) arrived.await()
            val color =
                when (fileId) {
                    PHOTO_SMALL, VIDEO_THUMBNAIL -> SMALL_COLOR
                    PHOTO_FULL -> FULL_COLOR
                    else -> OPENED_COLOR
                }
            val image = ColorImage(color.toArgb())
            // From the network, so the full size fades in as a downloaded one does.
            AsyncImagePainter.State.Success(
                image.asPainter(request.context),
                SuccessResult(image, request, DataSource.NETWORK),
            )
        }

    @Composable
    private fun Viewer() {
        // Coil asks the handler only in inspection mode.
        CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides handler) {
            MediaViewerScreen(
                state = state,
                onEvent = { event ->
                    if (event is MediaViewerEvent.PageSettled) {
                        state = state.copy(currentIndex = state.items.indexOfFirst { it.messageId == event.messageId })
                    }
                },
                onBack = {},
            )
        }
    }

    private fun openWithFlight() {
        showOverlay(viewer = { Viewer() })
        openViewer()
        framesUntil { flight.phase == MediaFlightPhase.Open }
    }

    private fun openWithoutFlight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) { Viewer() } }
    }

    private fun neighbourPage(): Rect? =
        composeRule
            .onAllNodes(hasContentDescription(NEIGHBOUR, substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .singleOrNull()
            ?.boundsInRoot

    /**
     * The neighbour's picture, sampled near the left edge of the part of its page in the window (clear of the controls
     * and the progress indicator): the run of rows around the middle that are not the screen's background. Null while
     * less than [MIN_VISIBLE] pixels of the page are in the window.
     */
    private fun shown(): Shown? {
        val page = neighbourPage()?.takeIf { it.width >= MIN_VISIBLE } ?: return null
        val pixels = pixels()
        val x = (page.left + page.width / SAMPLE_PART).toInt()
        val middle = pixels.height / 2
        val background = pixels[x, pixels.height / BACKGROUND_PART]
        assertTrue("the neighbour's page is empty at $page", pixels[x, middle] != background)
        var top = middle
        while (top > 0 && pixels[x, top - 1] != background) top--
        var bottom = middle
        while (bottom < pixels.height - 1 && pixels[x, bottom + 1] != background) bottom++
        return Shown(page.left, top, bottom, pixels[x, middle])
    }

    /** Drags to the neighbour and lets the pager settle on it, recording every frame that has it in view. */
    private fun swipeToNeighbour(): List<Shown> {
        framesUntil { neighbourPage() != null }
        // The neighbour is composed beside the window once the opened photo rests; what it has fades in there.
        repeat(FRAMES_AFTER) { frame() }
        val record = mutableListOf<Shown>()
        composeRule.onRoot().performTouchInput { down(center) }
        repeat(DRAG_STEPS) {
            composeRule.onRoot().performTouchInput { moveBy(Offset(-width * DRAG_STEP, 0f)) }
            frame()
            shown()?.let(record::add)
        }
        composeRule.onRoot().performTouchInput { up() }
        var frames = 0
        while ((state.currentIndex != 1 || neighbourPage()?.left != 0f) && frames < MAX_FRAMES) {
            frame()
            shown()?.let(record::add)
            frames++
        }
        assertEquals("the pager did not settle on the neighbour: $record", 1, state.currentIndex)
        assertEquals("the neighbour's page is not at rest: $record", 0f, neighbourPage()?.left)
        repeat(FRAMES_AFTER) {
            frame()
            record += requireNotNull(shown())
        }
        assertTrue("the drag was never in view: $record", record.any { it.left > 0f })
        return record
    }

    private fun arrivalFrames(arrive: () -> Unit): List<Shown> {
        composeRule.runOnUiThread { arrive() }
        return List(FRAMES_AFTER) {
            frame()
            requireNotNull(shown())
        }
    }

    /** The state's files with [file] changed. */
    private fun having(file: Pair<Int, FileState>) = (state.files + file).toImmutableMap()

    private fun assertSamePlace(record: List<Shown>) {
        val first = record.first()
        record.forEach {
            assertEquals(
                "the picture moved or resized: $record",
                first.top to first.bottom,
                it.top to it.bottom,
            )
        }
    }

    private fun photoArrivesWithoutFlashOrJump() {
        val swipe = swipeToNeighbour()
        assertTrue("not the smaller size: $swipe", swipe.all { it.color == SMALL_COLOR })
        val page = neighbourPage()

        val arrival =
            arrivalFrames {
                state = state.copy(files = having(PHOTO_FULL to FileState.Downloaded("/files/41.jpg", SIZE)))
                arrived.complete(Unit)
            }

        assertSamePlace(swipe + arrival)
        assertEquals("the page changed size", page, neighbourPage())
        assertEquals("the full size never showed: $arrival", FULL_COLOR, arrival.last().color)
        // Blue fading into green: never a third thing under them.
        assertTrue("something else showed: $arrival", arrival.all { it.color.red < FAINT })
    }

    private fun videoArrivesWithoutFlashOrJump() {
        state = content(videoNeighbour())
        composeRule.waitForIdle()
        val swipe = swipeToNeighbour()
        assertTrue("not the thumbnail: $swipe", swipe.all { it.color == SMALL_COLOR })
        val page = neighbourPage()

        val arrival =
            arrivalFrames {
                state =
                    state.copy(
                        files = having(VIDEO_FULL to FileState.Downloaded("/files/51.mp4", SIZE)),
                        playback =
                            VideoPlayback(NEIGHBOUR_ID, isPlaying = true, showsFrame = false, progress = { 0f }),
                    )
            }

        assertSamePlace(swipe + arrival)
        assertEquals("the page changed size", page, neighbourPage())
        assertTrue("the thumbnail left before a frame showed: $arrival", arrival.all { it.color == SMALL_COLOR })
    }

    @Test
    fun `a photo not downloaded shows its smaller size through the swipe and sharpens in place`() {
        openWithFlight()

        photoArrivesWithoutFlashOrJump()
    }

    @Test
    fun `without a flight a photo not downloaded shows its smaller size and sharpens in place`() {
        openWithoutFlight()

        photoArrivesWithoutFlashOrJump()
    }

    @Test
    fun `a video not downloaded keeps its thumbnail in place through the swipe and the file's arrival`() {
        state = content(videoNeighbour())
        openWithFlight()

        videoArrivesWithoutFlashOrJump()
    }

    @Test
    fun `without a flight a video not downloaded keeps its thumbnail in place`() {
        state = content(videoNeighbour())
        openWithoutFlight()

        videoArrivesWithoutFlashOrJump()
    }

    private fun item(
        messageId: Long,
        media: ViewerMedia,
        sender: String,
    ) = MediaItem(
        messageId = messageId,
        media = media,
        sender = UiText.Plain(sender),
        date = "Oct 18, 9:41 AM",
        caption = FormattedText("", persistentListOf()),
        isHidden = false,
    )

    private fun photo(
        small: Int,
        full: Int,
    ): ViewerMedia {
        val sizes =
            persistentListOf(
                PhotoSize("m", 320, 240, FileRef(small, SIZE)),
                PhotoSize("y", 1280, 960, FileRef(full, SIZE)),
            )
        return ViewerMedia.Image(Photo(sizes, minithumbnail = null), sizes.last())
    }

    private fun photoNeighbour() = photo(PHOTO_SMALL, PHOTO_FULL)

    private fun videoNeighbour(): ViewerMedia =
        ViewerMedia.Clip(
            Video(
                duration = 60,
                width = 1920,
                height = 1080,
                minithumbnail = null,
                thumbnail = Thumbnail(ThumbnailFormat.Jpeg, 320, 180, FileRef(VIDEO_THUMBNAIL, SIZE)),
                supportsStreaming = false,
                file = FileRef(VIDEO_FULL, SIZE),
            ),
        )

    /** The flown photo, on the device, and after it [neighbour], whose full file is not. */
    private fun content(neighbour: ViewerMedia) =
        MediaViewerUiState.Content(
            items = persistentListOf(item(MESSAGE, photo(10, 11), "Ada"), item(NEIGHBOUR_ID, neighbour, NEIGHBOUR)),
            currentIndex = 0,
            count = null,
            files =
                persistentMapOf(
                    11 to FileState.Downloaded("/files/11.jpg", SIZE),
                    PHOTO_SMALL to FileState.Downloaded("/files/40.jpg", SIZE),
                    PHOTO_FULL to FileState.NotDownloaded(SIZE, canBeDownloaded = true),
                    VIDEO_THUMBNAIL to FileState.Downloaded("/files/50.jpg", SIZE),
                    VIDEO_FULL to FileState.NotDownloaded(SIZE, canBeDownloaded = true),
                ),
        )

    private companion object {
        const val NEIGHBOUR = "Neighbour"
        const val NEIGHBOUR_ID = 4L
        const val PHOTO_SMALL = 40
        const val PHOTO_FULL = 41
        const val VIDEO_THUMBNAIL = 50
        const val VIDEO_FULL = 51
        const val SIZE = 1_000L
        val OPENED_COLOR = Color.Red
        val SMALL_COLOR = Color.Blue
        val FULL_COLOR = Color.Green
        const val FAINT = 0.1f
        const val DRAG_STEPS = 6
        const val DRAG_STEP = 0.12f
        const val MIN_VISIBLE = 24
        const val SAMPLE_PART = 16
        const val BACKGROUND_PART = 5
        const val FRAMES_AFTER = 30
    }
}
