package dev.kyralabs.pingogram.feature.chat.ui.nowplaying

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.MEDIUM
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.listen.LocalListenBar
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the player pill (NA-01) at the top of a conversation: a voice message playing on a compact phone in
 * light, dark, right to left and at 200% font, and in a medium window, which offers Previous; a paused song with no
 * next one; and its controls' events and accessibility.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class NowPlayingBarScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<NowPlayingEvent>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    @Config(qualifiers = MEDIUM)
    fun medium() = capture(ScreenshotVariant.Medium)

    @Test
    fun rtl() = capture(ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    @Test
    fun songDark() = capture(ScreenshotVariant.Dark, "songDark", NowPlayingSamples.song)

    @Test
    fun `its controls send their events`() {
        setScreen(ScreenshotVariant.Light)

        composeRule.onNodeWithContentDescription("Pause").performClick()
        composeRule.onNodeWithContentDescription("Next").performClick()
        composeRule.onNodeWithContentDescription("Playback speed, 1.5 times").performClick()
        composeRule.onNodeWithText("Ada Lovelace").performClick()
        composeRule.onNodeWithContentDescription("Stop playing").performClick()

        assertEquals(
            listOf(
                NowPlayingEvent.PlayPause,
                NowPlayingEvent.Next,
                NowPlayingEvent.ChangeSpeed,
                NowPlayingEvent.Open,
                NowPlayingEvent.Stop,
            ),
            events,
        )
        composeRule.assertAccessible()
    }

    @Test
    fun `a phone in portrait leaves previous to the media controls`() {
        setScreen(ScreenshotVariant.Light)

        assertEquals(0, composeRule.onAllNodes(hasContentDescription("Previous")).fetchSemanticsNodes().size)
    }

    @Test
    @Config(qualifiers = MEDIUM)
    fun `wider windows offer previous`() {
        setScreen(ScreenshotVariant.Medium)

        composeRule.onNodeWithContentDescription("Previous").performClick()

        assertEquals(listOf(NowPlayingEvent.Previous), events)
    }

    @Test
    fun `a paused song offers play, no speed and no next one`() {
        setScreen(ScreenshotVariant.Light, NowPlayingSamples.song)

        composeRule.onNodeWithContentDescription("Next").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Play").performClick()

        assertEquals(listOf(NowPlayingEvent.PlayPause), events)
        assertEquals(0, composeRule.onAllNodes(hasSpeed).fetchSemanticsNodes().size)
    }

    private fun setScreen(
        variant: ScreenshotVariant,
        pill: NowPlayingPill = NowPlayingSamples.voice,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                val small = MaterialTheme.spacing.small
                CompositionLocalProvider(
                    LocalListenBar provides { padding: PaddingValues ->
                        NowPlayingBar(pill, { PROGRESS }, { events += it }, Modifier.padding(padding).padding(small))
                    },
                ) {
                    ChatScreen(state = ChatPreviewData.groupChat, onEvent = {}, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
        pill: NowPlayingPill = NowPlayingSamples.voice,
    ) {
        setScreen(variant, pill)
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val PROGRESS = 0.4f
        val hasSpeed = hasContentDescription("Playback speed", substring = true)
    }
}
