package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chat.ui.ScreenshotVariant
import dev.kyralabs.pingogram.feature.chat.ui.content.rememberSampleMinithumbnail
import dev.kyralabs.pingogram.feature.chat.ui.goldenPath
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Fixtures

/** Goldens of the hidden rows of people, places, files, sound, round videos and giveaways (FR-X25). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOtherKindsScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun contactLight() = capture(ScreenshotVariant.Light, "contactLight") { listOf(Fixtures.contact()) }

    @Test
    fun venueLight() = capture(ScreenshotVariant.Light, "venueLight") { listOf(Fixtures.venue()) }

    @Test
    fun documentLight() =
        capture(ScreenshotVariant.Light, "documentLight") {
            listOf(Fixtures.pictureDocument(rememberSampleMinithumbnail()))
        }

    @Test
    fun songLight() = capture(ScreenshotVariant.Light, "songLight") { listOf(Fixtures.song()) }

    @Test
    fun voiceLight() = capture(ScreenshotVariant.Light, "voiceLight") { listOf(Fixtures.voice()) }

    @Test
    fun videoNoteLight() =
        capture(ScreenshotVariant.Light, "videoNoteLight") {
            val transcript = BubbleTranscript.Shown(Fixtures.VIDEO_TRANSCRIPT)
            listOf(Fixtures.videoNote(rememberSampleMinithumbnail(), transcript))
        }

    @Test
    @Config(qualifiers = TALL)
    fun giveawayLight() = capture(ScreenshotVariant.Light, "giveawayLight") { listOf(Fixtures.giveaway()) }

    @Test
    fun winnersLight() = capture(ScreenshotVariant.Light, "winnersLight") { listOf(Fixtures.winners()) }

    @Test
    @Config(qualifiers = TALL)
    fun contactAndGiveawayDark() =
        capture(ScreenshotVariant.Dark, "contactAndGiveawayDark") {
            listOf(Fixtures.contact(), Fixtures.giveaway())
        }

    @Test
    @Config(sdk = [30], qualifiers = TALL)
    fun tonalCover() =
        capture(ScreenshotVariant.Light, "tonalCover") {
            listOf(Fixtures.contact(), Fixtures.song(), Fixtures.voice())
        }

    @Test
    @Config(fontScale = FONT_SCALE_200, qualifiers = TALL)
    fun largeText() = capture(ScreenshotVariant.Light, "largeText") { listOf(Fixtures.contact(), Fixtures.voice()) }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String,
        bubbles: @Composable () -> List<ChatItem.Bubble>,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalPrivacyScreen provides true) { PrivacyKindsRows(bubbles()) }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        /** A compact phone tall enough for every row of a capture. */
        const val TALL = "w411dp-h1600dp-xxhdpi"
    }
}
