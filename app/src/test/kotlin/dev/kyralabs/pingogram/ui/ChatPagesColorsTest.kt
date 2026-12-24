package dev.kyralabs.pingogram.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.domain.model.ChatExportJob
import dev.kyralabs.pingogram.core.domain.model.ChatExportOptions
import dev.kyralabs.pingogram.core.domain.model.LinkTarget
import dev.kyralabs.pingogram.core.domain.model.MemberFilter
import dev.kyralabs.pingogram.core.domain.repository.ChatExportJobs
import dev.kyralabs.pingogram.core.navigation.AddMembersRoute
import dev.kyralabs.pingogram.core.navigation.ChatBoostRoute
import dev.kyralabs.pingogram.core.navigation.ChatExportRoute
import dev.kyralabs.pingogram.core.navigation.ChatInfoRoute
import dev.kyralabs.pingogram.core.navigation.ChatMembersRoute
import dev.kyralabs.pingogram.core.navigation.ChatPermissionsRoute
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ChatSettingsRoute
import dev.kyralabs.pingogram.core.navigation.ChatStatisticsRoute
import dev.kyralabs.pingogram.core.navigation.ChatWallpaperRoute
import dev.kyralabs.pingogram.core.navigation.CommunityRoute
import dev.kyralabs.pingogram.core.navigation.EditChatInfoRoute
import dev.kyralabs.pingogram.core.navigation.EditInviteLinkRoute
import dev.kyralabs.pingogram.core.navigation.InviteLinksRoute
import dev.kyralabs.pingogram.core.navigation.JoinRequestsRoute
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.navigation.MemberRightsRoute
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute
import dev.kyralabs.pingogram.core.navigation.PollStatisticsRoute
import dev.kyralabs.pingogram.core.navigation.RecentActionsRoute
import dev.kyralabs.pingogram.core.navigation.ScheduledMessagesRoute
import dev.kyralabs.pingogram.core.navigation.StoryAlbumPickerRoute
import dev.kyralabs.pingogram.core.navigation.StoryAlbumRoute
import dev.kyralabs.pingogram.core.navigation.StoryViewerRoute
import dev.kyralabs.pingogram.core.navigation.WelcomeMessagesRoute
import dev.kyralabs.pingogram.core.navigation.WidgetReplyRoute
import dev.kyralabs.pingogram.core.notifications.di.ChatExportJobsModule
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.testing.warmChatWallpapers
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.wallpaper.LocalChatWallpapers
import dev.kyralabs.pingogram.navigation.openLinkTarget
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * Every page that belongs to a chat has the colors of its wallpaper (`docs/adr/0041-chat-colors-from-the-wallpaper.md`
 * §2), warm here, and what keeps the app's is named with its reason. A new destination with a chat in its route fails
 * here until it is on one of the two lists.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, ChatExportJobsModule::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-mdpi")
class ChatPagesColorsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also(ChatsScript::install)

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    /** Nothing is exported; the app's own jobs need WorkManager. */
    @BindValue
    @JvmField
    val exportJobs: ChatExportJobs =
        object : ChatExportJobs {
            override fun start(
                chatId: Long,
                chatTitle: String,
                options: ChatExportOptions,
            ) = Unit

            override fun cancel(chatId: Long) = Unit

            override fun job(chatId: Long) = flowOf<ChatExportJob?>(null)
        }

    private lateinit var navController: NavHostController

    private val inTheChatsColors =
        listOf(
            ChatRoute(ADA),
            ChatInfoRoute(GROUP),
            ChatMembersRoute(GROUP, MemberFilter.Recent.name),
            AddMembersRoute(GROUP, isChannel = false),
            MemberRightsRoute(GROUP, ADA, restrict = false),
            EditChatInfoRoute(GROUP),
            ChatPermissionsRoute(GROUP),
            ChatSettingsRoute(GROUP),
            JoinRequestsRoute(GROUP),
            RecentActionsRoute(GROUP),
            ChatStatisticsRoute(GROUP),
            PollStatisticsRoute(GROUP, messageId = 1),
            InviteLinksRoute(GROUP),
            EditInviteLinkRoute(GROUP),
            ChatBoostRoute(GROUP),
            WelcomeMessagesRoute(GROUP),
            StoryAlbumRoute(GROUP, albumId = 1),
            StoryAlbumRoute(ADA, albumId = 1),
            ChatExportRoute(GROUP),
            ScheduledMessagesRoute(GROUP),
            PinnedMessagesRoute(GROUP),
        )

    private val inTheAppsColors =
        listOf(
            // It previews the conversation itself.
            ChatWallpaperRoute::class,
            // The user's own albums only.
            StoryAlbumPickerRoute::class,
            // Dark or another app's in every chat, and the widget's.
            MediaViewerRoute::class,
            StoryViewerRoute::class,
            MiniAppRoute::class,
            WidgetReplyRoute::class,
        )

    @Test
    fun `every page of a chat has its colors`() {
        setApp()

        val others = inTheChatsColors.filterNot { isWarm(it) }

        assertEquals(emptyList<Any>(), others)
    }

    @Test
    fun `the user's own story album and a community, which lists several chats, keep the app's`() {
        setApp()

        assertFalse(isWarm(StoryAlbumRoute(ME, albumId = 1)))
        assertFalse(isWarm(CommunityRoute(communityId = 1)))
    }

    @Test
    fun `every destination with a chat in its route is on one of the lists`() {
        setApp()
        val listed = inTheChatsColors.map { it::class } + inTheAppsColors
        val pages = navController.graph.pages().filter { "chatId" in it.arguments }

        val others = pages.filter { page -> listed.none { page.hasRoute(it) } }

        assertEquals(emptyList<String?>(), others.map { it.route })
    }

    @Test
    fun `a forum's topics and a channel's direct messages have its colors`() {
        setApp()

        openChat(FORUM)
        await(ChatR.string.topics_error_title)
        assertTrue(isWarm())
        openChat(DIRECT_MESSAGES)
        await(ChatR.string.direct_error_title)
        assertTrue(isWarm())
    }

    @Test
    fun `the messages saved with a tag have the colors of Saved Messages`() {
        val tag = TdApi.SavedMessagesTag(TdApi.ReactionTypeEmoji("❤"), TAG, 3)
        tdlib.on(TdApi.GetSavedMessagesTags::class, TdResult.Success(TdApi.SavedMessagesTags(arrayOf(tag))))
        setApp()
        openChat(ME)
        await(hasText(TAG))

        composeRule.onNode(hasText(TAG)).performClick()

        await(ChatR.string.saved_tags_rename)
        composeRule.waitForIdle()
        assertTrue(isWarm())
    }

    private fun setApp() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalChatWallpapers provides
                    warmChatWallpapers(GROUP, FORUM, DIRECT_MESSAGES, ADA, ME, myUserId = ME),
            ) {
                PingogramTheme(dynamicColor = false) {
                    PingogramApp(
                        uiState = MainActivityUiState.SignedIn,
                        navController = rememberNavController().also { navController = it },
                    )
                }
            }
        }
        await(hasContentDescription(ADA_TITLE, substring = true))
        assertFalse("The app is blue", isWarm())
        runBlocking {
            tdlib.emit(TdApiFixtures.myIdOption(ME))
            groups.forEach { (chatId, group) ->
                tdlib.emit(TdApiFixtures.updateSupergroup(group))
                val type = TdApi.ChatTypeSupergroup(group.id, false)
                tdlib.emit(TdApiFixtures.updateNewChat(TdApiFixtures.chat(chatId, type, positions = emptyArray())))
            }
            val own = TdApiFixtures.chat(ME, TdApi.ChatTypePrivate(ME), positions = emptyArray())
            tdlib.emit(TdApiFixtures.updateNewChat(own))
        }
    }

    private val groups =
        mapOf(
            GROUP to TdApiFixtures.supergroup(id = 6),
            FORUM to TdApiFixtures.supergroup(id = 7, isForum = true),
            DIRECT_MESSAGES to
                TdApiFixtures.supergroup(id = 8).also {
                    it.isDirectMessagesGroup = true
                    it.isAdministeredDirectMessagesGroup = true
                },
        )

    private fun openChat(chatId: Long) =
        composeRule.runOnUiThread {
            navController.openLinkTarget(LinkTarget.Chat(chatId), fromOutside = false, onOpenSearch = {})
        }

    /** Whether the page at [route], opened from the chat list, is warm; it leaves the page again. */
    private fun isWarm(route: Any): Boolean {
        composeRule.runOnUiThread { navController.navigate(route) }
        composeRule.waitForIdle()
        assertTrue("$route shows", navController.currentDestination?.hasRoute(route::class) == true)
        return isWarm().also {
            composeRule.runOnUiThread { navController.popBackStack() }
            composeRule.waitForIdle()
        }
    }

    private fun isWarm() = composeRule.onNode(isRoot()).isWarm()

    private fun NavGraph.pages(): List<NavDestination> = flatMap { if (it is NavGraph) it.pages() else listOf(it) }

    private fun await(
        @StringRes text: Int,
    ) = await(hasText(RuntimeEnvironment.getApplication().getString(text)))

    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private companion object {
        const val ME = 1L
        const val GROUP = -1_000_000_000_006L
        const val FORUM = -1_000_000_000_007L
        const val DIRECT_MESSAGES = -1_000_000_000_008L
        const val TAG = "Ideas"
        const val TIMEOUT_MILLIS = 10_000L
    }
}
