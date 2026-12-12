package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.ui.component.floatingNavigationBarInsets
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The player pill on the tabs: above the floating navigation bar's place while something plays and the bar shows,
 * telling the shell the height it takes for the tabs' content to clear, and none (0) once it went.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class NowPlayingTabsPillTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var playing by mutableStateOf<NowPlayingState?>(null)
    private val events = mutableListOf<NowPlayingEvent>()
    private val opened = mutableListOf<Pair<Long, Long>>()

    // As the shell starts: no pill, no height.
    private var height = 0

    private fun showTabs() {
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                Box(Modifier.fillMaxSize()) {
                    TabsPill(
                        playing = playing,
                        onEvent = events::add,
                        onOpen = { chat, id -> opened += chat to id },
                        onHeight = { height = it },
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(floatingNavigationBarInsets())
                                .padding(horizontal = windowMargin()),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `what plays sits above the bar's place`() {
        playing = voice
        showTabs()

        composeRule.onRoot().captureRoboImage(goldenPath(javaClass, "light"))
    }

    @Test
    fun `it takes its height while it shows, and none once it went`() {
        showTabs()
        assertEquals(0, height)

        playing = voice
        composeRule.waitForIdle()
        assertTrue(height > 0)
        composeRule.onNodeWithText("Ada Lovelace").performClick()
        assertEquals(listOf(CHAT to MESSAGE), opened)
        assertEquals(listOf(NowPlayingEvent.Open), events)

        playing = null
        composeRule.waitForIdle()
        assertEquals(0, height)
        assertEquals(0, composeRule.onAllNodes(hasText("Ada Lovelace")).fetchSemanticsNodes().size)
    }

    private companion object {
        const val CHAT = 20L
        const val MESSAGE = 5L
        val voice = NowPlayingState(CHAT, MESSAGE, NowPlayingSamples.voice, progress = { 0.4f })
    }
}
