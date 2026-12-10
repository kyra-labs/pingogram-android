package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A sent message's state changing under the user's eyes (`docs/DESIGN_SYSTEM.md` §5, "send confirmation"): one check
 * turning into two, and the read color, fade in over a few frames instead of in one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleStatusTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a sent message's checks fade into the read ones`() {
        var status by mutableStateOf(OutgoingStatus.Sent)
        composeRule.setContent {
            PingogramTheme { SurfaceMeta(bubble(status), Modifier.testTag(META)) }
        }
        val sent = meta()

        composeRule.mainClock.autoAdvance = false
        status = OutgoingStatus.Read
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(PART_OF_A_FADE_MILLIS)
        val fading = meta()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val read = meta()

        assertFalse("The read checks did not change the meta", samePixels(sent, read))
        assertFalse("The meta was already read part of the way through the fade", samePixels(fading, read))
        assertFalse("The meta had not started to change part of the way through the fade", samePixels(fading, sent))
    }

    private fun meta(): ImageBitmap = composeRule.onNodeWithTag(META).captureToImage()

    private fun samePixels(
        a: ImageBitmap,
        b: ImageBitmap,
    ): Boolean {
        if (a.width != b.width || a.height != b.height) return false
        val first = a.toPixelMap()
        val second = b.toPixelMap()
        return (0 until first.width).all { x -> (0 until first.height).all { y -> first[x, y] == second[x, y] } }
    }

    private fun bubble(status: OutgoingStatus): ChatItem.Bubble {
        val formatted = FormattedText("Hello", persistentListOf())
        return ChatItem.Bubble(
            id = 1,
            isOutgoing = true,
            position = GroupPosition.Single,
            sender = UiText.Plain("Ada"),
            senderId = 2,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = "9:41 AM",
            isEdited = false,
            status = status,
            forwardedFrom = null,
            reply = null,
            content = MessageContent.Text(formatted, linkPreview = null),
            contentLabel = null,
            text = formatted,
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.Plain("Today"),
        )
    }

    private companion object {
        const val META = "meta"

        /** Into the fast effects spring, well before it settles. */
        const val PART_OF_A_FADE_MILLIS = 32L
    }
}
