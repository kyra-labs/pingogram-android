package dev.kyralabs.pingogram.feature.profile.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji

/**
 * A page with nothing but [header] at its top, for tests of how it is pulled: as wide as the window, or a pane of at
 * most [width] in it.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal class HeaderPullPage(
    private val rule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>,
    private val header: ProfileHeader,
    private val variant: ScreenshotVariant = ScreenshotVariant.Light,
    private val width: Dp = Dp.Infinity,
) {
    lateinit var pull: HeaderPicturePull
        private set

    /** The photos that were opened, and null for a tap on back. */
    val taps = mutableListOf<Long?>()

    fun show() {
        rule.setContent {
            Themed {
                val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                pull = rememberHeaderPicturePull(rememberLazyGridState(), behavior)
                Box(
                    Modifier
                        .widthIn(max = width)
                        .fillMaxSize()
                        .background(profilePageColor())
                        .testTag(PAGE),
                ) {
                    ProfileTopBar(
                        header = header,
                        scrollBehavior = behavior,
                        onBack = { taps += null },
                        modifier = Modifier.testTag(HEADER),
                        onOpenPhoto = { taps += it },
                        pull = pull,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    /** The theme and what the header's background emoji is drawn with. */
    @Composable
    private fun Themed(content: @Composable () -> Unit) =
        ScreenshotTheme(variant) {
            CompositionLocalProvider(LocalCustomEmoji provides remember { patternRenderer() }, content = content)
        }

    /** A finger that came down on the page has moved by [pixels]; it stays there. */
    fun drag(pixels: Float) {
        rule.runOnIdle { move(pixels) }
        rule.waitForIdle()
    }

    /** As [drag], but stops the clock, and returns the page in each of the next frames. */
    fun framesOfDrag(pixels: Float): List<Bitmap> {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { move(pixels) }
        val frames =
            List(FRAMES) {
                rule.mainClock.advanceTimeByFrame()
                picture()
            }
        rule.mainClock.autoAdvance = true
        return frames
    }

    private fun move(pixels: Float) {
        pull.touch()
        val way = Offset(0f, pixels)
        val taken = pull.onPreScroll(way, NestedScrollSource.UserInput)
        pull.onPostScroll(taken, way - taken, NestedScrollSource.UserInput)
    }

    /** Pulls the picture from rest to [progress] of its way. */
    fun pullTo(progress: Float) {
        drag(BARELY)
        drag(pull.way * progress - BARELY)
    }

    fun picture(): Bitmap = rule.onNodeWithTag(PAGE).captureToImage().asAndroidBitmap()

    companion object {
        const val PAGE = "page"
        const val HEADER = "header"
        private const val FRAMES = 4

        /** Less than half a pixel: the picture is lifted, but where it was. */
        const val BARELY = 0.4f
    }
}
