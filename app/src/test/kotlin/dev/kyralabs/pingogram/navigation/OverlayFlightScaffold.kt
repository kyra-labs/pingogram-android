package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.testing.WholeSlices
import dev.kyralabs.pingogram.core.ui.navigation.CoverBelow
import dev.kyralabs.pingogram.core.ui.navigation.LocalOverlaySlices
import dev.kyralabs.pingogram.core.ui.navigation.OVERLAY_TEST_TAG
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPage
import dev.kyralabs.pingogram.core.ui.transition.mediaFlightPagePicture
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.ui.ActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import dev.kyralabs.pingogram.core.navigation.ChatsRoute as Screen
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute as Picture

/**
 * What the overlay flight tests share: an overlay host over a conversation screen with one bubble, a viewer
 * overlay that sends its media out of it, and the frames of the test clock they are stepped on.
 */
abstract class OverlayFlightScaffold {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val flight = MediaFlight()
    protected lateinit var navController: NavHostController

    /** How many overlay contents are composed now: counted by an effect, as the semantics tree leaves early. */
    protected var composed = 0

    /** How often the destination's `media` was asked for. */
    protected var mediaCalls = 0

    /** The media the overlay's content sets as away once the flight is open; none unless a test sets it. */
    protected var movesAwayTo: MediaFlightKey? = null

    /** Where the overlay's page box was laid out last, in the window, and how large. */
    protected var pagePosition = Offset.Unspecified
    protected var pageSize = IntSize.Zero
    protected var overlayTaps = 0
    protected var otherBubble = false
    protected var belowFill = false

    /** The message of each overlay content that is composed now, in the order they came. */
    protected val composedMessages = mutableListOf<Long>()

    /** Whether the animations of the screen below stand still ([LocalAnimationsPaused]), as that screen reads it. */
    protected var belowPaused: () -> Boolean = { false }
    protected var screenTaps = 0

    protected fun Modifier.counting(onTap: () -> Unit) = pointerInput(Unit) { detectTapGestures { onTap() } }

    /**
     * [smallPage]: the page is a box smaller than the screen, centred, whose own colour flies with the media; otherwise
     * it fills the screen with its colour drawn behind the flying part. [bar]: the overlay also draws a bar of its own
     * colour at the top, outside the flying page. [taps]: the overlay and the screen each count their taps.
     * [withFlight]: the host has a flight. [covering]: the overlay hides the screen below. [seeBelow]: the screen
     * below is filled with [BELOW_COLOUR] and the flight's scrim is clear, so what the screen below draws shows.
     */
    protected fun setContent(
        withMedia: Boolean = true,
        smallPage: Boolean = false,
        bar: Boolean = false,
        taps: Boolean = false,
        withFlight: Boolean = true,
        covering: Boolean = false,
        seeBelow: Boolean = false,
    ) {
        belowFill = seeBelow
        val picture =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ClearScrim(seeBelow) {
                    val controller = rememberNavController().also { navController = it }
                    val overlays = rememberOverlayNavigator(controller)
                    CompositionLocalProvider(
                        LocalMediaFlightChat provides CHAT,
                        LocalOverlaySlices provides WholeSlices,
                    ) {
                        OverlayHost(overlays, flight = if (withFlight) flight else null) {
                            NavHost(controller, startDestination = Screen) {
                                composable<Screen> { ScreenBelow(taps, picture) }
                                overlay<Picture>(
                                    media =
                                        if (withMedia) {
                                            { entry ->
                                                mediaCalls++
                                                entry.toRoute<Picture>().let { MediaFlightKey(it.chatId, it.messageId) }
                                            }
                                        } else {
                                            null
                                        },
                                ) { entry ->
                                    val messageId = entry.toRoute<Picture>().messageId
                                    DisposableEffect(Unit) {
                                        composed++
                                        composedMessages += messageId
                                        onDispose {
                                            composed--
                                            composedMessages -= messageId
                                        }
                                    }
                                    val phase = flight.phase
                                    LaunchedEffect(phase) {
                                        val elsewhere = movesAwayTo
                                        if (phase == MediaFlightPhase.Open && elsewhere != null) flight.away = elsewhere
                                    }
                                    if (covering) CoverBelow { flight.coversBelow }
                                    ViewerPage(entry.toRoute<Picture>().messageId, smallPage, bar, taps)
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    /** [content] under a theme whose scrim is clear, while [clear]: the flight's scrim then hides nothing. */
    @Composable
    protected fun ClearScrim(
        clear: Boolean,
        content: @Composable () -> Unit,
    ) {
        if (!clear) return content()
        MaterialExpressiveTheme(
            colorScheme = MaterialTheme.colorScheme.copy(scrim = Color.Transparent),
            motionScheme = MaterialTheme.motionScheme,
            shapes = MaterialTheme.shapes,
            typography = MaterialTheme.typography,
            content = content,
        )
    }

    /** The screen below the overlays: the bubble of [MESSAGE] at its top left, and with [otherBubble] one under it. */
    @Composable
    protected fun ScreenBelow(
        taps: Boolean,
        picture: ImageBitmap,
    ) {
        belowPaused = LocalAnimationsPaused.current
        Column(
            Modifier
                .fillMaxSize()
                .testTag(SCREEN)
                .then(if (belowFill) Modifier.background(BELOW_COLOUR) else Modifier)
                .then(if (taps) Modifier.counting { screenTaps++ } else Modifier),
        ) {
            Bubble(MESSAGE, picture)
            if (otherBubble) Bubble(OTHER_MESSAGE, picture)
        }
    }

    @Composable
    protected fun Bubble(
        messageId: Long,
        picture: ImageBitmap,
    ) {
        Box(
            Modifier
                .size(BUBBLE_SIZE.dp)
                .mediaOrigin(messageId, RoundedCornerShape(CORNER.dp))
                .background(Color.Green),
        ) {
            Box(Modifier.fillMaxSize().mediaOriginPicture { picture })
        }
    }

    @Composable
    protected fun ViewerPage(
        messageId: Long,
        smallPage: Boolean,
        bar: Boolean,
        taps: Boolean,
    ) {
        val size = if (smallPage) Modifier.size(PAGE_WIDTH.dp, PAGE_HEIGHT.dp) else Modifier.fillMaxSize()
        val page =
            if (smallPage) {
                Modifier.mediaFlightPage(messageId).background(PAGE_COLOUR)
            } else {
                Modifier.background(PAGE_COLOUR).mediaFlightPage(messageId)
            }
        val onOverlay = if (taps) Modifier.counting { overlayTaps++ } else Modifier
        Box(Modifier.fillMaxSize().testTag(OVERLAY).then(onOverlay), contentAlignment = Alignment.Center) {
            Box(
                size
                    .onGloballyPositioned {
                        pagePosition = it.positionInWindow()
                        pageSize = it.size
                    }.then(page),
            ) {
                Box(Modifier.size(1.dp).mediaFlightPagePicture { true })
            }
            if (bar) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(BAR_HEIGHT.dp)
                        .background(BAR_COLOUR),
                )
            }
        }
    }

    protected fun open(
        messageId: Long = MESSAGE,
        chatId: Long = CHAT,
    ) = composeRule.runOnUiThread { navController.navigate(Picture(chatId = chatId, messageId = messageId)) }

    /** Whether the overlay's content is placed: it may exist, composed and applied, before it is. */
    protected fun contentPlaced(): Boolean =
        composeRule.onAllNodesWithTag(OVERLAY).fetchSemanticsNodes().any { it.layoutInfo.isPlaced }

    protected fun frame() = composeRule.mainClock.advanceTimeByFrame()

    protected fun frames(until: () -> Boolean): Int {
        var count = 0
        while (!until() && count < MAX_FRAMES) {
            frame()
            count++
        }
        assertTrue("not done after $count frames", count < MAX_FRAMES)
        return count
    }

    protected fun pop() = composeRule.runOnUiThread { navController.popBackStack() }

    protected fun onScreen() = navController.currentDestination?.hasRoute<Screen>() == true

    protected fun snapshot() = composeRule.onRoot().captureToImage().toPixelMap()

    /** Whether the screen below is drawn: its fill is at the corner of the window ([setContent] with `seeBelow`). */
    protected fun belowDrawn(): Boolean {
        val image = snapshot()
        val pixel = image[(image.width * CORNER_AT).toInt(), (image.height * CORNER_AT).toInt()]
        return abs(pixel.red - BELOW_COLOUR.red) + abs(pixel.green - BELOW_COLOUR.green) +
            abs(pixel.blue - BELOW_COLOUR.blue) < BELOW_TOLERANCE
    }

    protected fun popAndSettle() {
        pop()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        frames { flight.phase == MediaFlightPhase.Idle }
    }

    protected companion object {
        val PAGE_COLOUR = Color.Yellow
        const val SCREEN = "screen"
        const val OVERLAY = "viewer-page"
        const val MESSAGE = 7L
        const val CHAT = 1L
        const val OTHER_CHAT = 2L
        val KEY = MediaFlightKey(CHAT, MESSAGE)
        const val OTHER_MESSAGE = 8L
        val OTHER_KEY = MediaFlightKey(CHAT, OTHER_MESSAGE)
        const val BUBBLE_SIZE = 80
        const val CORNER = 12
        const val PICTURE_SIZE = 16
        const val MAX_FRAMES = 300
        const val PAGE_WIDTH = 200
        const val PAGE_HEIGHT = 300
        const val OVERSHOOT_PX = 24f
        const val CORNER_AT = 0.93f
        const val GRID = 8
        const val WHOLE = 0.98f
        val BAR_COLOUR = Color.Magenta
        const val BAR_HEIGHT = 40
        const val FAR_PX = 600
        const val CENTRE_AT = 0.5f
        const val CORNER_START = 0.05f
        const val CORNER_END = 0.95f
        val BELOW_COLOUR = Color.Cyan
        const val BELOW_TOLERANCE = 0.05f
        const val SETTLED_FRAMES = 3
    }
}
