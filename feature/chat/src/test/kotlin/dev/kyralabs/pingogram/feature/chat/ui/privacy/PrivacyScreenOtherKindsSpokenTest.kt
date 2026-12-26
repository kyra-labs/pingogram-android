package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.transcription.BubbleTranscript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Fixtures

/**
 * What screen readers hear of a row the privacy screen hides (`REQUIREMENTS.md` FR-X25): its sender and "Show", with
 * none of its names, places or words, in the description or in an action; off, the row is as ever.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOtherKindsSpokenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nodes by lazy { PrivacyRowNodes(composeRule) }

    @Test
    fun `a hidden contact's name and phone are not spoken`() =
        assertSpokenHidden(Fixtures.contact(), Fixtures.contactWords)

    @Test
    fun `a hidden venue's name and address are not spoken`() = assertSpokenHidden(Fixtures.venue(), Fixtures.venueWords)

    @Test
    fun `a hidden location's coordinates are not spoken`() =
        assertSpokenHidden(Fixtures.location(), Fixtures.locationWords)

    @Test
    fun `a hidden file's name is not spoken`() = assertSpokenHidden(Fixtures.document(), Fixtures.documentWords)

    @Test
    fun `a hidden song's title and performer are not spoken`() {
        assertSpokenHidden(Fixtures.song(), Fixtures.songWords)
        assertPlayerAction(R.string.content_play)
    }

    @Test
    fun `a hidden voice message's transcript is not spoken, and it can still be played`() {
        assertSpokenHidden(Fixtures.voice(), Fixtures.transcriptWords)
        assertPlayerAction(R.string.content_play)
    }

    @Test
    fun `a hidden voice message that plays can still be paused`() {
        show(Fixtures.voice(), privacyScreen = true, Playback(isPlaying = true, progress = { 0f }))

        assertTrue("hidden", nodes.isHidden())
        assertPlayerAction(R.string.content_pause)
    }

    @Test
    fun `a hidden round video's transcript is not spoken`() =
        assertSpokenHidden(
            Fixtures.videoNote(transcript = BubbleTranscript.Shown(Fixtures.VIDEO_TRANSCRIPT)),
            Fixtures.videoTranscriptWords,
        )

    @Test
    fun `a hidden giveaway's channels and prize are not spoken or offered`() =
        assertSpokenHidden(Fixtures.giveaway(), Fixtures.channelNames + "harmonica")

    @Test
    fun `a hidden giveaway's winners are not spoken or offered`() =
        assertSpokenHidden(Fixtures.winners(), Fixtures.winnerNames)

    @Test
    fun `a hidden game's title is not spoken`() = assertSpokenHidden(Fixtures.game(), listOf("Kazoo"))

    @Test
    fun `a hidden invoice's title is not spoken`() = assertSpokenHidden(Fixtures.invoice(), listOf("Heliotrope"))

    @Test
    fun `off, a contact is spoken`() = assertShown(Fixtures.contact(), listOf("Ada", "Lovelace"))

    @Test
    fun `off, a venue is spoken by its name`() = assertShown(Fixtures.venue(), listOf("Brandenburger"))

    @Test
    fun `off, a file is spoken`() = assertShown(Fixtures.document(), Fixtures.documentWords)

    @Test
    fun `off, a song is spoken`() = assertShown(Fixtures.song(), Fixtures.songWords)

    @Test
    fun `off, a voice message's transcript is spoken`() = assertShown(Fixtures.voice(), Fixtures.transcriptWords)

    @Test
    fun `off, a giveaway's channels are offered`() = assertShown(Fixtures.giveaway(), Fixtures.channelNames)

    @Test
    fun `off, a giveaway's winners are offered`() = assertShown(Fixtures.winners(), Fixtures.winnerNames)

    private fun show(
        bubble: ChatItem.Bubble,
        privacyScreen: Boolean,
        playback: Playback = Playback.Stopped,
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides privacyScreen) {
                    PrivacyKindsRows(listOf(bubble), playback = playback)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertSpokenHidden(
        bubble: ChatItem.Bubble,
        words: List<String>,
    ) {
        show(bubble, privacyScreen = true)

        val spoken = nodes.description()
        val actions = nodes.actionLabels()
        assertEquals(nodes.string(R.string.chat_privacy_hidden, Fixtures.SENDER), spoken)
        assertEquals("words in the description", emptyList<String>(), words.filter { it in spoken })
        assertTrue("no Show among $actions", nodes.string(R.string.chat_privacy_show) in actions)
        assertEquals(
            "actions carrying the message's words",
            emptyList<String>(),
            actions.filter { action -> words.any { it in action } },
        )
    }

    private fun assertPlayerAction(label: Int) {
        val actions = nodes.actionLabels()
        assertTrue("no ${nodes.string(label)} among $actions", nodes.string(label) in actions)
    }

    /** Each of [words] is in the description or in an action's name. */
    private fun assertShown(
        bubble: ChatItem.Bubble,
        words: List<String>,
    ) {
        show(bubble, privacyScreen = false)

        val heard = listOf(nodes.description()) + nodes.actionLabels()
        assertEquals("hidden", false, nodes.isHidden())
        assertEquals("missing from $heard", emptyList<String>(), words.filterNot { word -> heard.any { word in it } })
    }
}
