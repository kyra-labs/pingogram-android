package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedCard
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedCardItem
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedClip
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPageEvent
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedPagePreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A pinned card's media on the pinned messages page (`docs/DESIGN_SYSTEM.md` §6 "Pinned messages bar") is usable: a
 * photo, video or GIF opens in the media viewer, a round video shows in the chat, where it plays.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PinnedCardMediaTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<PinnedPageEvent>()

    @Test
    fun `a photo opens in the media viewer`() {
        setCard(CARD.copy(photo = photo(width = 1200, height = 800)))

        composeRule.onNodeWithContentDescription(string(UiR.string.preview_photo)).performClick()

        assertEquals(listOf(PinnedPageEvent.OpenMedia(CARD.messageId)), events)
        composeRule.assertAccessible()
    }

    @Test
    fun `a video opens in the media viewer`() {
        setCard(CARD.copy(clip = PinnedClip(fileId = 1, width = 1280, height = 720, duration = 42)))

        composeRule.onNodeWithContentDescription(string(UiR.string.preview_video)).performClick()

        assertEquals(listOf(PinnedPageEvent.OpenMedia(CARD.messageId)), events)
        composeRule.assertAccessible()
    }

    @Test
    fun `a round video, which the media viewer does not play, shows in the chat`() {
        setCard(CARD.copy(clip = PinnedClip(fileId = 1, width = 384, height = 384, duration = 9, isRound = true)))

        composeRule.onNodeWithContentDescription(string(UiR.string.preview_video_message)).performClick()

        assertEquals(listOf(PinnedPageEvent.Jump(CARD.messageId)), events)
        composeRule.assertAccessible()
    }

    private fun setCard(card: PinnedCard) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PinnedCardItem(card = card, shape = RectangleShape, canUnpin = false, onEvent = { events += it })
            }
        }
        composeRule.waitForIdle()
    }

    private fun photo(
        width: Int,
        height: Int,
    ) = Photo(persistentListOf(PhotoSize("y", width, height, FileRef(id = 1, size = 1))), minithumbnail = null)

    private fun string(id: Int): String = composeRule.activity.getString(id)

    private companion object {
        /** A card with text only, which each test gives its media. */
        val CARD: PinnedCard =
            PinnedPagePreviewData.cards.first().copy(photo = null, clip = null, file = null, link = null)
    }
}
