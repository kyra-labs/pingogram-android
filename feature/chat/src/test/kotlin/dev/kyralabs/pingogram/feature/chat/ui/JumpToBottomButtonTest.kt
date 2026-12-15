package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The jump to the newest message (owner decision 2026-12-04, `docs/DESIGN_SYSTEM.md` §13.5 "Jump buttons"): centred
 * on the conversation, round with no unread messages, a pill with the count inside ("99+" at most, in the goldens)
 * with some, and "Jump to mention" above it, which stays put as the jump button comes and goes. Goldens in light and
 * dark.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class JumpToBottomButtonTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `with no unread messages it is round and centred on the conversation`() {
        setScreen(ScreenshotVariant.Light, unread = 0)

        val jump = jump().getBoundsInRoot()
        assertEquals((jump.bottom - jump.top).value, (jump.right - jump.left).value, PX)
        assertCentred(jump)
        composeRule.assertAccessible()
    }

    @Test
    fun `unread messages widen it into a pill, read with the count`() {
        setScreen(ScreenshotVariant.Light, unread = MANY)

        val jump = jump().getBoundsInRoot()
        assertTrue(jump.right - jump.left > jump.bottom - jump.top)
        assertCentred(jump)
        composeRule.onNodeWithContentDescription("$MANY", substring = true).assertExists()
    }

    @Test
    fun `jump to mention stays put as the jump button leaves`() {
        var reachedEnd by mutableStateOf(false)
        setScreen(ScreenshotVariant.Light, unread = 0, mentions = 2) { reachedEnd }
        val before = mention().getBoundsInRoot()

        reachedEnd = true
        composeRule.waitForIdle()

        jump().assertDoesNotExist()
        assertEquals(before, mention().getBoundsInRoot())
        assertCentred(before)
    }

    @Test
    fun noUnreadLight() = capture("noUnread", ScreenshotVariant.Light, unread = 0)

    @Test
    fun noUnreadDark() = capture("noUnread", ScreenshotVariant.Dark, unread = 0)

    @Test
    fun threeLight() = capture("three", ScreenshotVariant.Light, unread = 3)

    @Test
    fun threeDark() = capture("three", ScreenshotVariant.Dark, unread = 3)

    @Test
    fun manyLight() = capture("many", ScreenshotVariant.Light, unread = MANY)

    @Test
    fun manyDark() = capture("many", ScreenshotVariant.Dark, unread = MANY)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun manyFontScale200() = capture("many", ScreenshotVariant.Light, unread = MANY, name = "fontScale200")

    @Test
    fun mentionLight() = capture("mention", ScreenshotVariant.Light, unread = 3, mentions = 2)

    @Test
    fun mentionDark() = capture("mention", ScreenshotVariant.Dark, unread = 3, mentions = 2)

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        state: String,
        variant: ScreenshotVariant,
        unread: Int,
        mentions: Int = 0,
        name: String = variant.goldenName,
    ) {
        setScreen(variant, unread, mentions)
        captureScreenRoboImage(goldenPath(javaClass, "$state.$name"))
    }

    /** A private chat whose history does not reach its newest message, so the jump button shows. */
    private fun setScreen(
        variant: ScreenshotVariant,
        unread: Int,
        mentions: Int = 0,
        reachedEnd: () -> Boolean = { false },
    ) {
        val state = ChatPreviewData.privateChat
        val content = state.content as ChatContent.Content
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatScreen(
                    state =
                        state.copy(
                            content = content.copy(reachedEnd = reachedEnd()),
                            unreadCount = unread,
                            unreadMentionCount = mentions,
                        ),
                    onEvent = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertCentred(bounds: DpRect) {
        val window = composeRule.onRoot().getBoundsInRoot()
        assertEquals((window.right - bounds.right).value, bounds.left.value, PX)
    }

    private fun jump() =
        composeRule.onNodeWithContentDescription(string(R.string.chat_jump_to_bottom), substring = true)

    private fun mention() =
        composeRule.onNodeWithContentDescription(string(R.string.chat_jump_to_mention), substring = true)

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val MANY = 1_234

        /** A pixel at xxhdpi, in dp: bounds are rounded to pixels. */
        const val PX = 0.5f
    }
}
