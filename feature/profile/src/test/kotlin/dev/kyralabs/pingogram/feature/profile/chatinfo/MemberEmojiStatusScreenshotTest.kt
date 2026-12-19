package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.compose.runtime.CompositionLocalProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.feature.profile.chatinfo.preview.ChatInfoPreviewData
import dev.kyralabs.pingogram.feature.profile.ui.COMPACT
import dev.kyralabs.pingogram.feature.profile.ui.EmojiStatusFakes
import dev.kyralabs.pingogram.feature.profile.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.profile.ui.ScreenshotVariant
import kotlinx.collections.immutable.toImmutableList
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of the members' emoji statuses after their names on the members page, as their profiles show them: the
 * owner's two-color one, an administrator's single-color one in the name's color before their tag, a member's before
 * theirs; light, dark, right to left and at 200% font scale, where the name ellipsizes before the status and the tag.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MemberEmojiStatusScreenshotTest {
    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun rtl() = capture(ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = 2f)
    fun fontScale200() = capture(ScreenshotVariant.Light)

    private fun capture(variant: ScreenshotVariant) {
        val renderer = EmojiStatusFakes.renderer()
        captureRoboImage {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalCustomEmoji provides renderer) {
                    ChatMembersScreen(withStatuses, {}, {})
                }
            }
        }
    }

    private companion object {
        /** Grace (the owner), Ada (an administrator with a tag) and Alan (a member with a tag) have emoji statuses. */
        val statuses = mapOf(1L to EmojiStatusFakes.STAR, 2L to EmojiStatusFakes.HEART, 3L to EmojiStatusFakes.STAR)

        val withStatuses =
            ChatInfoPreviewData.membersPage.copy(
                list =
                    MembersList.Content(
                        items =
                            ChatInfoPreviewData.members
                                .map { member ->
                                    val id = (member.sender as? MessageSender.User)?.userId
                                    member.copy(emojiStatusId = statuses[id] ?: 0L)
                                }.toImmutableList(),
                        totalCount = 1_024,
                    ),
            )
    }
}
