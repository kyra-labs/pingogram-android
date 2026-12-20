package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.ChatListHeaderActions
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A narrow phone, where the header has the least room. */
private const val NARROW = "w360dp-h800dp-xxhdpi"

/** The same phone on its side. */
private const val NARROW_LANDSCAPE = "w800dp-h360dp-land-xxhdpi"

/**
 * The Chats header's overflow menu (`docs/DESIGN_SYSTEM.md` §6 "Chat list top bar"): on a narrow phone with every
 * button that comes and goes showing, those that do not fit move into "More options", which a screen reader names and
 * whose menu items open their pages; search and the avatar stay. Goldens at 360 dp, at 200% font, in landscape, right
 * to left, and with the menu open.
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = NARROW)
class ChatListHeaderOverflowTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var draftsOpened = 0
    private val events = mutableListOf<ChatListEvent>()
    private val actions =
        ChatListHeaderActions(
            search = GlobalSearchState(),
            searchOpen = mutableStateOf(false),
            openSearch = {},
            openAccount = {},
            openDrafts = { draftsOpened++ },
        )

    private val moreOptions get() = string(R.string.chat_list_more_options)

    @Test
    fun `on a narrow phone the buttons that do not fit move into More options, and search and the avatar stay`() {
        showAll()

        composeRule
            .onNodeWithContentDescription(string(R.string.chat_list_archived_chats), substring = true)
            .assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(string(R.string.mentions_title), substring = true)
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.chat_list_search)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.chat_list_your_profile)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(moreOptions)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.assertAccessible()

        composeRule.onNodeWithContentDescription(moreOptions).performClick()
        composeRule.waitForIdle()

        MENU.forEach { label -> composeRule.onNodeWithText(label).assertIsDisplayed() }
        // In this order, top to bottom.
        val tops =
            MENU.map { label ->
                composeRule
                    .onNodeWithText(label)
                    .fetchSemanticsNode()
                    .boundsInRoot.top
            }
        assertEquals(tops.sorted(), tops)
        composeRule.onNodeWithText(string(R.string.chat_list_archived_chats)).assertDoesNotExist()
        composeRule.assertAccessible()
    }

    @Test
    fun `a menu item opens its page and closes the menu`() {
        showAll()
        composeRule.onNodeWithContentDescription(moreOptions).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.drafts_title)).performClick()
        composeRule.waitForIdle()

        assertEquals(1, draftsOpened)
        composeRule.onNodeWithText(string(R.string.drafts_title)).assertDoesNotExist()
    }

    @Test
    fun `Mark all mentions as read follows Mentions & replies in the menu and sends its event`() {
        showAll()
        composeRule.onNodeWithContentDescription(moreOptions).performClick()
        composeRule.waitForIdle()

        assertEquals(0, events.count { it == ChatListEvent.MarkAllMentionsRead })

        composeRule.onNodeWithText(MARK_ALL).performClick()
        composeRule.waitForIdle()

        assertEquals(1, events.count { it == ChatListEvent.MarkAllMentionsRead })
        composeRule.onNodeWithText(MARK_ALL).assertDoesNotExist()
    }

    @Test
    fun `without unread mentions the menu has no Mark all mentions as read`() {
        showAll(mentions = 0)
        composeRule.onNodeWithContentDescription(moreOptions).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.mentions_title)).assertIsDisplayed()
        composeRule.onNodeWithText(MARK_ALL).assertDoesNotExist()
    }

    @Test
    fun `while Mentions & replies is in the bar the menu has no Mark all mentions as read`() {
        // Without the hidden archive, Mentions & replies is the button that fits.
        showAll(state = ChatListPreviewData.throughProxy)
        composeRule.onNodeWithContentDescription(moreOptions).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(string(R.string.drafts_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.mentions_title)).assertDoesNotExist()
        composeRule.onNodeWithText(MARK_ALL).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `on a usual phone the usual buttons stay as they were, without More options`() {
        show(ChatListPreviewData.throughProxy, ChatListPreviewData.summary, HeaderDownloads.Hidden)

        composeRule.onNodeWithContentDescription(string(R.string.chat_list_proxy_on)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(moreOptions).assertDoesNotExist()
    }

    @Test
    fun allEightLight() = capture("allEight.light")

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun allEightFontScale200() = capture("allEight.fontScale200")

    @Test
    @Config(qualifiers = NARROW_LANDSCAPE)
    fun allEightLandscape() = capture("allEight.landscape")

    @Test
    fun allEightRtl() = capture("allEight.rtl", ScreenshotVariant.Rtl)

    @Test
    fun menuLight() = capture("menu.light", openMenu = true)

    @Test
    fun menuDark() = capture("menu.dark", ScreenshotVariant.Dark, openMenu = true)

    private fun capture(
        name: String,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        openMenu: Boolean = false,
    ) {
        showAll(variant)
        if (openMenu) {
            composeRule.onNodeWithContentDescription(moreOptions).performClick()
            composeRule.waitForIdle()
        }
        captureScreenRoboImage(goldenPath(javaClass, name))
    }

    /** Every button that comes and goes: hidden archive, mentions, a draft, an unanswered chat, a download, a proxy. */
    private fun showAll(
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        mentions: Int = MENTIONS,
        state: ChatListUiState = ChatListPreviewData.contentWithHiddenArchive.copy(throughProxy = true),
    ) = show(
        state = state,
        summary =
            ChatListPreviewData.summary.copy(
                mentionChats = mentions,
                hasDrafts = true,
                hasUnanswered = true,
            ),
        downloads = HeaderDownloads.Running(files = FILES, progress = PROGRESS),
        variant = variant,
    )

    private fun show(
        state: ChatListUiState,
        summary: ChatListSummary,
        downloads: HeaderDownloads,
        variant: ScreenshotVariant = ScreenshotVariant.Light,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                CompositionLocalProvider(LocalHeaderDownloads provides { downloads }) {
                    ChatListScreen(
                        state = state,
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
        const val MENTIONS = 3
        const val FILES = 3
        const val PROGRESS = 0.45f

        const val MARK_ALL = "Mark all mentions as read"

        /** The menu's items on a narrow phone, after the archive that stays in the bar. */
        val MENU =
            listOf("Mentions & replies", MARK_ALL, "Drafts", "Unanswered", "Downloads, 3 files, 45%", "Proxy on")
    }
}
