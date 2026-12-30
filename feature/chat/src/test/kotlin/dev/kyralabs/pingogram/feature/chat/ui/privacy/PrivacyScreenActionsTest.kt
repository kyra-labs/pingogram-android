package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.attach.MessageUpload
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyActionsFixtures as Fixtures
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Kinds

/**
 * Screen readers' actions on a message the privacy screen hides do no more than a tap may (`REQUIREMENTS.md` FR-X25):
 * what a tap on it opens, loads or answers is offered only once "Show" was chosen; a voice message and a song, whose
 * controls answer the first tap, keep theirs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenActionsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nodes by lazy { PrivacyRowNodes(composeRule) }
    private val events = mutableListOf<ChatEvent>()

    @Test
    fun `a hidden photo offers Open only once shown`() = assertOnceShown(Fixtures.photo(), openMedia)

    @Test
    fun `a hidden video offers Open only once shown`() = assertOnceShown(Fixtures.video(), openMedia)

    @Test
    fun `a hidden GIF offers Open only once shown`() = assertOnceShown(Fixtures.gif(), openMedia)

    @Test
    fun `a hidden album offers Open only once shown`() = assertOnceShown(Fixtures.album(), openMedia)

    @Test
    fun `a hidden round video offers Open only once shown`() = assertOnceShown(Kinds.videoNote(), openMedia)

    @Test
    fun `a hidden location offers Open only once shown`() =
        assertOnceShown(Kinds.location(), ChatEvent.OpenLocation(Fixtures.ID))

    @Test
    fun `a hidden venue offers Open only once shown`() =
        assertOnceShown(Kinds.venue(), ChatEvent.OpenLocation(Fixtures.ID))

    @Test
    fun `a hidden file offers Open only once shown`() = assertOnceShown(Kinds.document(), openFile, Kinds.downloaded())

    @Test
    fun `a hidden picture sent as a file offers Open only once shown`() =
        assertOnceShown(Kinds.pictureDocument(), openFile, Kinds.downloaded())

    @Test
    fun `a hidden file offers its download only once shown`() =
        assertOnceShown(
            Kinds.document(),
            ChatEvent.DownloadFile(Kinds.DOCUMENT_FILE),
            label = R.string.content_download,
        )

    @Test
    fun `a hidden voice message still plays`() =
        assertPlaysHidden(Kinds.voice(), ChatEvent.PlayPause(Fixtures.ID, Kinds.VOICE_FILE))

    @Test
    fun `a hidden song still plays`() =
        assertPlaysHidden(Kinds.song(), ChatEvent.PlayPause(Fixtures.ID, Kinds.SONG_FILE))

    @Test
    fun `a hidden message offers Show and what its menu has, and the rest once shown`() {
        show(Fixtures.withEverything(Fixtures.photo()), uploads = uploads)

        val own = strings(R.string.selection_start, R.string.message_actions)
        assertEquals(strings(R.string.chat_privacy_show) + own, nodes.actionLabels())

        nodes.show(nodes.string(R.string.chat_privacy_show))
        val expected = aroundIt + strings(R.string.content_open) + suggested + buttons + reactions + own
        assertEquals(expected, nodes.actionLabels())
    }

    @Test
    fun `a hidden voice message keeps every action that answers the first tap`() {
        show(Fixtures.withEverything(Kinds.voice()), uploads = uploads)

        val own = strings(R.string.selection_start, R.string.message_actions)
        val play = strings(R.string.content_play)
        val expected = strings(R.string.chat_privacy_show) + aroundIt + play + suggested + buttons + reactions + own
        assertEquals(expected, nodes.actionLabels())
    }

    private val openMedia = ChatEvent.OpenMedia(Fixtures.ID)
    private val openFile = ChatEvent.OpenFile(Fixtures.ID, Kinds.DOCUMENT_FILE)
    private val uploads = persistentMapOf(Fixtures.ID to MessageUpload(progress = 0.5f))

    // What `PrivacyActionsFixtures.withEverything` brings, in the order it is offered.
    private val aroundIt by lazy {
        strings(
            R.string.attach_cancel_upload,
            R.string.chat_reply_open,
            R.string.chat_open_profile,
            R.string.chat_forward_open_source,
            R.string.thread_open_comments,
        )
    }
    private val suggested by lazy {
        strings(R.string.suggested_post_approve_action, R.string.suggested_post_decline_action)
    }
    private val buttons = listOf("Turn on reminders", "Next ›")
    private val reactions by lazy {
        listOf("👍", "🔥", "🎉", "🦆").map { nodes.string(R.string.message_reaction_add, it) } +
            strings(R.string.message_reactions_all)
    }

    private fun strings(vararg ids: Int): List<String> = ids.map { nodes.string(it) }

    private fun show(
        bubble: ChatItem.Bubble,
        fileState: FileState? = null,
        uploads: ImmutableMap<Long, MessageUpload> = persistentMapOf(),
    ) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides true) {
                    PrivacyKindsRows(listOf(bubble), { events += it }, fileState = fileState, uploads = uploads)
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("hidden at first", nodes.isHidden())
    }

    private fun assertOnceShown(
        bubble: ChatItem.Bubble,
        expected: ChatEvent,
        fileState: FileState? = null,
        label: Int = R.string.content_open,
    ) {
        show(bubble, fileState)
        val action = nodes.string(label)
        val hidden = nodes.actionLabels()
        assertTrue("'$action' while hidden in $hidden", action !in hidden)

        nodes.show(nodes.string(R.string.chat_privacy_show))

        assertEquals("sent by Show", emptyList<ChatEvent>(), events)
        nodes.show(action)
        assertEquals("sent by '$action'", listOf(expected), events)
    }

    private fun assertPlaysHidden(
        bubble: ChatItem.Bubble,
        expected: ChatEvent,
    ) {
        show(bubble)

        nodes.show(nodes.string(R.string.content_play))

        assertEquals(listOf(expected), events)
        assertTrue("still hidden", nodes.isHidden())
    }
}
