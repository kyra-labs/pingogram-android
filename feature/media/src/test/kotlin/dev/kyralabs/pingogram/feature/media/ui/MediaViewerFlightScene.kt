package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.testing.WholeSlices
import dev.kyralabs.pingogram.core.ui.navigation.LocalOverlaySlices
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.LocalMediaFlightChat
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightKey
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPlace
import dev.kyralabs.pingogram.core.ui.transition.mediaOrigin
import dev.kyralabs.pingogram.core.ui.transition.mediaOriginPicture
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import dev.kyralabs.pingogram.feature.media.ui.preview.PreviewImages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * What the viewer's flight tests share: the screen in an overlay host over a conversation with one bubble, or over a
 * profile with one picture, on the test clock, the flight it carries, and the steps that open the viewer and step
 * frames while capturing them.
 */
abstract class MediaViewerFlightScene {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    protected val flight = MediaFlight()
    protected lateinit var navController: NavHostController

    protected fun pixels(): PixelMap = composeRule.onRoot().captureToImage().toPixelMap()

    protected fun showOverlay(
        place: MediaFlightPlace = MediaFlightPlace.Message,
        shape: CornerBasedShape = RoundedCornerShape(BUBBLE_CORNER.dp),
        themeMode: ThemeMode = ThemeMode.Dark,
        viewer: @Composable () -> Unit = {
            MediaViewerScreen(
                state = MediaPreviewData.photo,
                onEvent = {},
                onBack = {},
            )
        },
    ) {
        val bubble =
            ImageBitmap(PICTURE_SIZE, PICTURE_SIZE).also {
                val paint = Paint().apply { color = Color.Red }
                Canvas(it).drawRect(0f, 0f, PICTURE_SIZE.toFloat(), PICTURE_SIZE.toFloat(), paint)
            }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalMediaFlightChat provides CHAT,
                // The viewer's screen composed whole in its first slice: the same frames on every machine.
                LocalOverlaySlices provides WholeSlices,
            ) {
                PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                    PreviewImages {
                        val controller = rememberNavController().also { navController = it }
                        val overlays = rememberOverlayNavigator(controller)
                        OverlayHost(overlays, flight = flight) {
                            NavHost(controller, startDestination = ChatsRoute) {
                                composable<ChatsRoute> {
                                    val surface = MaterialTheme.colorScheme.surface
                                    Box(
                                        Modifier.fillMaxSize().then(
                                            if (place.isProfile) Modifier.background(surface) else Modifier,
                                        ),
                                    ) {
                                        Box(
                                            Modifier
                                                .offset(BUBBLE_OFFSET.dp, BUBBLE_OFFSET.dp)
                                                .size(BUBBLE_SIZE.dp)
                                                .mediaOrigin(MESSAGE, shape, place),
                                        ) {
                                            Box(Modifier.fillMaxSize().mediaOriginPicture { bubble })
                                        }
                                        if (place.isProfile) CarouselPhoto(bubble)
                                    }
                                }
                                overlay<MediaViewerRoute>(
                                    media = {
                                        it.toRoute<MediaViewerRoute>().let { r ->
                                            MediaFlightKey(r.chatId, r.messageId, place)
                                        }
                                    },
                                ) {
                                    viewer()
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

    /** The place of the photo after [MESSAGE]'s in the profile's carousel. */
    @Composable
    private fun CarouselPhoto(picture: ImageBitmap) {
        Box(
            Modifier
                .offset(BUBBLE_OFFSET.dp, (2 * BUBBLE_OFFSET + BUBBLE_SIZE).dp)
                .size(BUBBLE_SIZE.dp)
                .mediaOrigin(MESSAGE + 1, RoundedCornerShape(BUBBLE_CORNER.dp), MediaFlightPlace.ProfileCarousel),
        ) {
            Box(Modifier.fillMaxSize().mediaOriginPicture { picture })
        }
    }

    protected fun openViewer() {
        composeRule.runOnUiThread { navController.navigate(MediaViewerRoute(chatId = CHAT, messageId = MESSAGE)) }
    }

    protected fun frame() {
        composeRule.mainClock.advanceTimeByFrame()
        pixels()
    }

    protected fun framesUntil(done: () -> Boolean) {
        var frames = 0
        while (!done() && frames < MAX_FRAMES) {
            frame()
            frames++
        }
        assertTrue("not done after $frames frames", frames < MAX_FRAMES)
    }

    protected companion object {
        const val MESSAGE = 1L
        const val CHAT = 3L
        val FLOWN_KEY = MediaFlightKey(CHAT, MESSAGE)
        const val PICTURE_SIZE = 16
        const val BUBBLE_OFFSET = 24
        const val BUBBLE_SIZE = 120
        const val BUBBLE_CORNER = 12
        const val MAX_FRAMES = 300
    }
}
