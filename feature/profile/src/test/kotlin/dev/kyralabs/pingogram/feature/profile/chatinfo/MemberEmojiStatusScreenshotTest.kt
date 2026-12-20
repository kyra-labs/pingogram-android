package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.feature.profile.chatinfo.preview.ChatInfoPreviewData
import dev.kyralabs.pingogram.feature.profile.ui.COMPACT
import dev.kyralabs.pingogram.feature.profile.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.profile.ui.EmojiStatusFakes
import dev.kyralabs.pingogram.feature.profile.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.profile.ui.ScreenshotVariant
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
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
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun light() = capture(ScreenshotVariant.Light)

    @Test
    fun dark() = capture(ScreenshotVariant.Dark)

    @Test
    fun rtl() = capture(ScreenshotVariant.Rtl)

    @Test
    @Config(fontScale = 2f)
    fun fontScale200() = capture(ScreenshotVariant.Light, "fontScale200")

    // The statuses' pictures load after the first frame, so the golden waits for them.
    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        variant: ScreenshotVariant,
        name: String = variant.goldenName,
    ) {
        val renderer = EmojiStatusFakes.renderer()
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalCustomEmoji provides renderer) {
                    ChatMembersScreen(withStatuses, {}, {})
                }
            }
        }
        composeRule.waitForIdle()
        captureScreenRoboImage("src/test/snapshots/${javaClass.name}.$name.png")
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
