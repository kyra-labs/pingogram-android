package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.ui.focus.ChatListFocus
import dev.kyralabs.pingogram.feature.chats.ui.focus.FocusPreviewData
import dev.kyralabs.pingogram.feature.chats.ui.focus.LocalChatListFocus
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Chats header's shortcut chips (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar", owner decision 2026-12-21): each
 * only under its condition, Mentions & replies always, opening its page, heard as the header buttons were; gone from
 * the collapsed bar; with goldens of them in light and dark.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = NARROW)
class HeaderShortcutChipsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatListEvent>()
    private val opened = mutableListOf<String>()
    private val actions =
        ChatListHeaderActions(
            search = GlobalSearchState(),
            searchOpen = mutableStateOf(false),
            openSearch = {},
            openAccount = {},
            openMentions = { opened += "mentions" },
            openDrafts = { opened += "drafts" },
            openUnanswered = { opened += "unanswered" },
            openDownloads = { opened += "downloads" },
            openProxies = { opened += "proxies" },
        )

    @Test
    fun `with nothing else to offer only Mentions & replies shows`() {
        show(Chips.OnlyMentions)

        composeRule.onNodeWithContentDescription(MENTIONS_SPOKEN).assertHasClickAction()
        listOf("Archived chats", "Drafts", "Unanswered", "Downloads", "Proxy on").forEach {
            composeRule.onNodeWithContentDescription(it, substring = true).assertDoesNotExist()
        }
    }

    @Test
    fun `without unread mentions Mentions & replies still shows, named for its page`() {
        show(Chips.OnlyMentions, summary = ChatListPreviewData.summary.copy(mentionChats = 0))

        composeRule
            .onNodeWithContentDescription(string(R.string.mentions_title))
            .assertHasClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
    }

    @Test
    fun `each chip shows under its condition and opens its page`() {
        show(Chips.All)

        ALL_SPOKEN.forEach { composeRule.onNodeWithContentDescription(it).performScrollTo().performClick() }

        assertEquals(1, events.count { it == ChatListEvent.OpenArchive })
        assertEquals(listOf("mentions", "drafts", "unanswered", "downloads", "proxies"), opened)
    }

    @Test
    fun `at 360 dp the chips stay on one line and scroll sideways to the last`() {
        show(Chips.All)

        val tops =
            ALL_SPOKEN.map {
                composeRule
                    .onNodeWithContentDescription(it)
                    .fetchSemanticsNode()
                    .positionInRoot.y
            }
        assertEquals(1, tops.distinct().size)
        composeRule.onNodeWithContentDescription("Proxy on").assertIsNotDisplayed()

        composeRule.onNodeWithContentDescription("Proxy on").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription(ARCHIVE_SPOKEN).assertIsNotDisplayed()
    }

    @Test
    fun `Drafts stays away while its setting is off`() {
        show(Chips.All, swipes = ChatSwipes(draftsButton = false))

        composeRule.onNodeWithContentDescription("Drafts").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Unanswered").assertExists()
    }

    @Test
    fun `screen readers hear what they heard from the header buttons, and the chips are accessible`() {
        show(Chips.All)

        ALL_SPOKEN.forEach {
            composeRule
                .onNodeWithContentDescription(it)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        }
        composeRule
            .onNodeWithContentDescription("Proxy on")
            .assert(
                SemanticsMatcher("taps to open the proxy settings") {
                    it.config.getOrNull(SemanticsActions.OnClick)?.label == string(R.string.chat_list_proxy_open)
                },
            )
        // The labels show (the goldens), but are read only through each chip's description, never twice.
        listOf("3 mentions", "Downloads, 45%").forEach {
            composeRule.onNodeWithText(it, useUnmergedTree = true).assertDoesNotExist()
        }
        composeRule.assertAccessible()
    }

    @Test
    fun `the downloads chip says how far they are, or that they are done`() {
        val resources = RuntimeEnvironment.getApplication().resources

        assertEquals("Downloads, 45%", downloadsChipText(HeaderDownloads.Running(3, 0.45f), resources))
        assertEquals("Downloads", downloadsChipText(HeaderDownloads.Running(3, null), resources))
        assertEquals("Downloads, done", downloadsChipText(HeaderDownloads.Done, resources))
    }

    @Test
    fun `the collapsed bar holds only search and the avatar`() {
        show(Chips.All)

        composeRule.onNode(hasTestTag("chat_list")).performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        ALL_SPOKEN.forEach {
            composeRule.onNodeWithContentDescription(it).assertDoesNotExist()
        }
        composeRule.onNodeWithContentDescription(string(R.string.chat_list_search)).assertExists()
        composeRule.onNodeWithContentDescription(string(R.string.chat_list_your_profile)).assertExists()
    }

    @Test
    fun allLight() = capture("all.light", Chips.All)

    @Test
    fun scrolledToEndLight() = capture("scrolledToEnd.light", Chips.All, scrolledToEnd = true)

    @Test
    fun scrolledToEndDark() = capture("scrolledToEnd.dark", Chips.All, ScreenshotVariant.Dark, scrolledToEnd = true)

    @Test
    fun allDark() = capture("all.dark", Chips.All, ScreenshotVariant.Dark)

    @Test
    fun onlyMentionsLight() = capture("onlyMentions.light", Chips.OnlyMentions)

    @Test
    fun onlyMentionsDark() = capture("onlyMentions.dark", Chips.OnlyMentions, ScreenshotVariant.Dark)

    @Test
    fun downloadingLight() = capture("downloading.light", Chips.Downloading)

    @Test
    fun downloadingDark() = capture("downloading.dark", Chips.Downloading, ScreenshotVariant.Dark)

    @Test
    fun downloadsDoneLight() = capture("downloadsDone.light", Chips.DownloadsDone)

    @Test
    fun downloadsDoneDark() = capture("downloadsDone.dark", Chips.DownloadsDone, ScreenshotVariant.Dark)

    @Test
    fun collapsedLight() = capture("collapsed.light", Chips.All, collapsed = true)

    @Test
    fun collapsedDark() = capture("collapsed.dark", Chips.All, ScreenshotVariant.Dark, collapsed = true)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200Light() = capture("fontScale200.light", Chips.All)

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun fontScale200Dark() = capture("fontScale200.dark", Chips.All, ScreenshotVariant.Dark)

    @Test
    @Config(qualifiers = LANDSCAPE_PHONE)
    fun landscapeLight() = capture("landscape.light", Chips.All)

    @Test
    @Config(qualifiers = LANDSCAPE_PHONE)
    fun landscapeDark() = capture("landscape.dark", Chips.All, ScreenshotVariant.Dark)

    @Test
    fun focusLight() = capture("focus.light", Chips.All, focus = true)

    @Test
    fun focusDark() = capture("focus.dark", Chips.All, ScreenshotVariant.Dark, focus = true)

    @Test
    fun notConnectedLight() = capture("notConnected.light", Chips.NotConnected)

    @Test
    fun notConnectedDark() = capture("notConnected.dark", Chips.NotConnected, ScreenshotVariant.Dark)

    /** What the header offers. */
    private enum class Chips(
        val state: ChatListUiState,
        val summary: ChatListSummary,
        val downloads: HeaderDownloads,
    ) {
        OnlyMentions(ChatListPreviewData.content, ChatListPreviewData.summary, HeaderDownloads.Hidden),
        All(ChatListPreviewData.everyShortcut, ChatListPreviewData.summaryWithPages, Running),
        Downloading(ChatListPreviewData.content, ChatListPreviewData.summary, Running),
        DownloadsDone(ChatListPreviewData.content, ChatListPreviewData.summary, HeaderDownloads.Done),
        NotConnected(
            ChatListPreviewData.everyShortcut.copy(connection = ChatListPreviewData.connecting.connection),
            ChatListPreviewData.summaryWithPages,
            Running,
        ),
    }

    private fun capture(
        name: String,
        chips: Chips,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        collapsed: Boolean = false,
        focus: Boolean = false,
        scrolledToEnd: Boolean = false,
    ) {
        show(chips, variant = variant, focus = focus)
        if (scrolledToEnd) composeRule.onNodeWithContentDescription("Proxy on").performScrollTo()
        if (collapsed) {
            composeRule.onNode(hasTestTag("chat_list")).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    private fun show(
        chips: Chips,
        summary: ChatListSummary = chips.summary,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        swipes: ChatSwipes = ChatSwipes(),
        focus: Boolean = false,
    ) {
        val chatListFocus = if (focus) ChatListFocus(pill = { FocusPreviewData.pill }, onOpen = {}) else null
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(
                    LocalHeaderDownloads provides { chips.downloads },
                    LocalChatSwipes provides swipes,
                    LocalChatListFocus provides chatListFocus,
                ) {
                    ChatListScreen(
                        state = chips.state,
                        onEvent = { events += it },
                        summary = { summary },
                        headerActions = actions,
                        onEditFolder = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        /** Three files downloading, 45% of the way. */
        val Running = HeaderDownloads.Running(files = 3, progress = 0.45f)

        const val ARCHIVE_SPOKEN = "Archived chats, 2 unread chats"
        const val MENTIONS_SPOKEN = "Mentions & replies, 3 chats with unread mentions"
        const val DOWNLOADS_SPOKEN = "Downloads, 3 files, 45%"

        /** What screen readers hear from every chip, in order. */
        val ALL_SPOKEN = listOf(ARCHIVE_SPOKEN, MENTIONS_SPOKEN, "Drafts", "Unanswered", DOWNLOADS_SPOKEN, "Proxy on")

        /** A phone on its side. */
        const val LANDSCAPE_PHONE = "w891dp-h411dp-land-xxhdpi"
    }
}

/** A 360 dp wide phone, where all six chips are wider than the screen and scroll. */
private const val NARROW = "w360dp-h780dp-xxhdpi"
