package dev.kyralabs.pingogram.feature.chat.ui

import android.content.pm.ApplicationInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Goldens of "More" at the end of a message's menu, from the bottom and next to the message (`docs/DESIGN_SYSTEM.md` §6
 * "Message actions"), with five actions switched off: closed, and open on a phone, in a short window and in a wide one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MenuMoreScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun sheetClosedLight() = capture("sheet.closed.light", opens = false)

    @Test
    fun sheetOpenLight() = capture("sheet.open.light")

    @Test
    fun sheetOpenDark() = capture("sheet.open.dark", ThemeMode.Dark)

    @Test
    fun sheetOpenRtl() {
        // As the app's manifest says; without it a window of its own, which the sheet has, stays left to right.
        with(composeRule.activity.applicationInfo) { flags = flags or ApplicationInfo.FLAG_SUPPORTS_RTL }
        capture("sheet.open.rtl", layoutDirection = LayoutDirection.Rtl)
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun sheetOpenFontScale200() = capture("sheet.open.fontScale200", held = null)

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun sheetOpenLandscape() = capture("sheet.open.landscape", held = null)

    @Test
    @Config(qualifiers = EXPANDED)
    fun sheetOpenWide() = capture("sheet.open.wide")

    @Test
    fun menuClosedLight() = captureMenu("menu.closed.light", opens = false)

    @Test
    fun menuOpenLight() = captureMenu("menu.open.light")

    @Test
    fun menuOpenDark() = captureMenu("menu.open.dark", ThemeMode.Dark)

    @Test
    fun menuOpenRtl() = captureMenu("menu.open.rtl", layoutDirection = LayoutDirection.Rtl)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun menuOpenFontScale200() = captureMenu("menu.open.fontScale200", held = NEWEST)

    @Test
    @Config(qualifiers = EXPANDED)
    fun menuOpenWide() = captureMenu("menu.open.wide")

    @Test
    fun sheetWithoutReactionsLight() = capture("sheet.noReactions.light", ThemeMode.Light, off = NO_REACTIONS)

    @Test
    fun menuWithoutReactionsLight() = captureMenu("menu.noReactions.light", off = NO_REACTIONS)

    private fun captureMenu(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        opens: Boolean = true,
        off: ImmutableSet<MessageMenuItem> = OFF,
        held: String = GRACE,
    ) = capture(name, themeMode, layoutDirection, opens, MessageMenuStyle.NextToMessage, off, held)

    /** Of the message that is [held], or the menu alone where that message has no room on the screen. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun capture(
        name: String,
        themeMode: ThemeMode = ThemeMode.Light,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        opens: Boolean = true,
        style: MessageMenuStyle = MessageMenuStyle.FromBottom,
        off: ImmutableSet<MessageMenuItem> = OFF,
        held: String? = GRACE,
    ) {
        val sheet = ChatPreviewData.incomingMessageActions.copy(actions = ACTIONS)
        var state by mutableStateOf(ChatPreviewData.groupChat.copy(messageActions = sheet.takeIf { held == null }))
        val onEvent = { event: ChatEvent ->
            if (event is ChatEvent.ShowMessageActions) {
                val actions = sheet.copy(messageId = event.messageId, reactionsMessageId = event.messageId)
                state = state.copy(messageActions = actions)
            }
        }
        composeRule.setContent {
            PingogramTheme(themeMode = themeMode, dynamicColor = false) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides layoutDirection,
                    LocalSwitchedOffActions provides off,
                    LocalMessageMenuStyle provides style,
                ) {
                    ChatScreen(state, onEvent, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()
        held?.let(composeRule::holdBubble)
        composeRule.waitForIdle()
        if (opens) {
            val more = composeRule.activity.getString(R.string.message_actions_more)
            composeRule.onNode(hasText(more) and hasClickAction()).performScrollTo().performClick()
            composeRule.waitForIdle()
        }
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val FONT_SCALE_200 = 2f
        const val GRACE = "Has anyone tried the expressive motion scheme yet?"
        const val NEWEST = "Reading it now."
        const val LANDSCAPE = "w891dp-h411dp-xxhdpi"
        val ACTIONS =
            persistentListOf(
                MessageAction.Reply,
                MessageAction.ReplyElsewhere,
                MessageAction.RemindMe,
                MessageAction.Copy,
                MessageAction.CopyLink,
                MessageAction.Forward,
                MessageAction.Pin,
                MessageAction.Bookmark,
                MessageAction.Select,
                MessageAction.Report,
                MessageAction.Delete,
            )
        val OFF =
            persistentSetOf(
                MessageMenuItem.ReplyElsewhere,
                MessageMenuItem.RemindMe,
                MessageMenuItem.CopyLink,
                MessageMenuItem.Bookmark,
                MessageMenuItem.Report,
            )
        val NO_REACTIONS = persistentSetOf(MessageMenuItem.Reactions, MessageMenuItem.Forward)
    }
}
