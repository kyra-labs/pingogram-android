package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.content.PaidPostSamples
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Fixtures

/**
 * Taps under the privacy screen (`REQUIREMENTS.md` FR-X25): the first only shows a row, but the player's controls of a
 * voice message and a song answer at once, and only a covered part shows those.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOtherKindsTapsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nodes by lazy { PrivacyRowNodes(composeRule) }
    private val events = mutableListOf<ChatEvent>()
    private var bubble by mutableStateOf<ChatItem.Bubble?>(null)
    private var playback by mutableStateOf(Playback.Stopped)

    @Test
    fun `a location opens on the second tap only`() =
        assertSecondTapActs(Fixtures.location(), ChatEvent.OpenLocation(Fixtures.ID)) { nodes.text("52.5") }

    @Test
    fun `a venue opens on the second tap only`() =
        assertSecondTapActs(Fixtures.venue(), ChatEvent.OpenLocation(Fixtures.ID)) { nodes.text("Pariser") }

    @Test
    fun `a downloaded file opens on the second tap only`() =
        assertSecondTapActs(
            Fixtures.document(),
            ChatEvent.OpenFile(Fixtures.ID, Fixtures.DOCUMENT_FILE),
            Fixtures.downloaded(),
        ) { nodes.text("ledger") }

    @Test
    fun `a file's download button downloads on the second tap only`() =
        assertSecondTapActs(Fixtures.document(), ChatEvent.DownloadFile(Fixtures.DOCUMENT_FILE)) {
            nodes.described(nodes.string(R.string.content_download))
        }

    @Test
    fun `a round video plays on the second tap only`() =
        assertSecondTapActs(Fixtures.videoNote(), ChatEvent.PlayPause(Fixtures.ID, Fixtures.VIDEO_NOTE_FILE)) {
            nodes.described(nodes.string(R.string.content_round_video_message))
        }

    @Test
    fun `a giveaway's channel opens on the second tap only`() =
        assertSecondTapActs(Fixtures.giveaway(), ChatEvent.OpenChat(PaidPostSamples.OTHER_CHANNEL)) {
            nodes.text("Kotlin Daily")
        }

    @Test
    fun `a giveaway's winner opens on the second tap only`() =
        assertSecondTapActs(Fixtures.winners(), ChatEvent.OpenProfile(PaidPostSamples.WINNER_MEERA)) {
            nodes.text("Meera")
        }

    @Test
    fun `a contact shows on a tap`() {
        show(Fixtures.contact())

        nodes.tap(nodes.text("Lovelace"))

        assertEquals("hidden", false, nodes.isHidden())
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `a hidden voice message plays at the first tap and stays hidden`() =
        assertPlaysHidden(Fixtures.voice(), Fixtures.VOICE_FILE)

    @Test
    fun `a hidden song plays at the first tap and stays hidden`() =
        assertPlaysHidden(Fixtures.song(), Fixtures.SONG_FILE)

    @Test
    fun `a tap on a voice message's transcript only shows it`() =
        assertPartShows(Fixtures.voice()) { nodes.text("turquoise") }

    @Test
    fun `a tap on a voice message's caption only shows it`() =
        assertPartShows(Fixtures.voice(caption = Fixtures.CAPTION)) { nodes.text("walrus") }

    @Test
    fun `a tap on a song's title only shows it`() = assertPartShows(Fixtures.song()) { nodes.text("Clair de lune") }

    @Test
    fun `a tap on a song's performer only shows it`() = assertPartShows(Fixtures.song()) { nodes.text("Debussy") }

    @Test
    fun `a tap on a song's caption only shows it`() =
        assertPartShows(Fixtures.song(caption = Fixtures.CAPTION)) { nodes.text("walrus") }

    @Test
    fun `a hidden voice message's waveform seeks at the first tap`() {
        show(Fixtures.voice())

        nodes.tap(nodes.described(nodes.string(dev.kyralabs.pingogram.core.ui.R.string.preview_voice_message)))

        assertEquals(
            "seeks in $events",
            listOf(Fixtures.ID),
            events.filterIsInstance<ChatEvent.Seek>().map { it.messageId },
        )
        assertEquals(events.size, 1)
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `a hidden song's progress bar seeks at the first tap`() {
        playback = Playback(isPlaying = true, progress = { HALF })
        show(Fixtures.song())

        nodes.tap(composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress), true))

        assertEquals(
            "seeks in $events",
            listOf(Fixtures.ID),
            events.filterIsInstance<ChatEvent.Seek>().map { it.messageId },
        )
        assertEquals(events.size, 1)
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `a hidden voice message's speed changes at the first tap`() {
        playback = Playback(isPlaying = true, progress = { HALF })
        show(Fixtures.voice())

        nodes.tap(nodes.described(nodes.string(R.string.content_speed_normal)))

        assertEquals(listOf<ChatEvent>(ChatEvent.ChangePlaybackSpeed), events)
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `a transcript that arrives while playing hides the row, and pause works at once`() {
        playback = Playback(isPlaying = true, progress = { HALF })
        show(Fixtures.voice(transcript = null))
        assertEquals("hidden before the transcript", false, nodes.isHidden())

        bubble = Fixtures.voice()
        composeRule.waitForIdle()

        assertTrue("hidden once transcribed", nodes.isHidden())
        nodes.tap(nodes.described(nodes.string(R.string.content_pause)))
        assertEquals(listOf<ChatEvent>(ChatEvent.PlayPause(Fixtures.ID, Fixtures.VOICE_FILE)), events)
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `every control of a hidden voice message's row can be reached`() {
        show(Fixtures.voice())

        composeRule.assertAccessible()
    }

    @Test
    fun `every control of a hidden giveaway's row can be reached`() {
        show(Fixtures.giveaway())

        composeRule.assertAccessible()
    }

    private fun show(
        shown: ChatItem.Bubble,
        fileState: FileState? = null,
    ) {
        bubble = shown
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides true) {
                    PrivacyKindsRows(listOfNotNull(bubble), { events += it }, playback, fileState)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertSecondTapActs(
        shown: ChatItem.Bubble,
        expected: ChatEvent,
        fileState: FileState? = null,
        node: () -> SemanticsNodeInteraction,
    ) {
        show(shown, fileState)
        assertTrue("hidden at first", nodes.isHidden())

        nodes.tap(node())

        assertEquals("sent by the first tap", emptyList<ChatEvent>(), events)
        assertEquals("hidden after the first tap", false, nodes.isHidden())

        nodes.tap(node())

        assertEquals("sent by the second tap", listOf(expected), events)
    }

    private fun assertPlaysHidden(
        shown: ChatItem.Bubble,
        fileId: Int,
    ) {
        show(shown)
        assertTrue("hidden at first", nodes.isHidden())

        nodes.tap(nodes.described(nodes.string(R.string.content_play)))

        assertEquals(listOf<ChatEvent>(ChatEvent.PlayPause(Fixtures.ID, fileId)), events)
        assertTrue("still hidden", nodes.isHidden())
    }

    private fun assertPartShows(
        shown: ChatItem.Bubble,
        part: () -> SemanticsNodeInteraction,
    ) {
        show(shown)
        assertTrue("hidden at first", nodes.isHidden())

        nodes.tap(part())

        assertEquals("hidden after the tap", false, nodes.isHidden())
        assertEquals(emptyList<ChatEvent>(), events)
    }

    private companion object {
        const val HALF = 0.5f
    }
}
