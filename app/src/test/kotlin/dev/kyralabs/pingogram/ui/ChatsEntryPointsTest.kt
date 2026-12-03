package dev.kyralabs.pingogram.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkTarget
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import dev.kyralabs.pingogram.navigation.ChatToOpen
import dev.kyralabs.pingogram.navigation.TopLevelDestination
import dev.kyralabs.pingogram.navigation.navigateToTopLevelDestination
import dev.kyralabs.pingogram.navigation.openLinkTarget
import dev.kyralabs.pingogram.navigation.openShare
import dev.kyralabs.pingogram.share.IncomingShare
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE_TITLE
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import javax.inject.Inject

/**
 * The ways into a chat from outside the app (`docs/adr/0049-chat-list-under-the-conversation.md` §2): a notification,
 * a conversation shortcut and a chat widget ([ChatToOpen]), a link and a Direct Share from another app. Each opens the
 * chat in the Chats tab's pane, which on one pane is the saved chat over the list, not a pushed [ChatRoute], so Back
 * shows the list. Real view models and repositories run on a [FakeTdlibClient] bound with Hilt, with [ChatsScript].
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = COMPACT)
class ChatsEntryPointsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Inject
    lateinit var shares: ShareInbox

    private lateinit var navController: NavHostController

    /** The chat a notification, a conversation shortcut or a chat widget asks for, until the app opened it. */
    private var chatToOpen by mutableStateOf<ChatToOpen?>(null)

    /** What another app shared, until the app opened it. */
    private var shareToOpen by mutableStateOf<IncomingShare?>(null)

    @Test
    fun `a notification's chat opens over the list at a cold start`() {
        chatToOpen = ChatToOpen(ADA)
        setApp()

        awaitMessage(ADA)

        assertOverList()
        assertEquals(null, chatToOpen)
        pressBack()
        awaitRow(ADA_TITLE)
        assertNoMessage(ADA)
    }

    @Test
    fun `at a cold start, a notification's chat composes first and the list after the chat's first frame`() {
        chatToOpen = ChatToOpen(ADA)
        val counter = RecompositionCounter(clock = { composeRule.mainClock.currentTime })
        var shown by mutableStateOf(false)
        composeRule.setContent { if (shown) App() }
        counter.start()
        shown = true

        awaitMessage(ADA)

        assertListAfterChat(counter)
        assertOverList()
        pressBack()
        awaitRow(ADA_TITLE)
    }

    @Test
    fun `at a cold start, a Direct Share's chat composes first and the list after the chat's first frame`() {
        hiltRule.inject()
        shareToOpen = IncomingShare(SharedContent(FormattedText(SHARED_TEXT, persistentListOf())), chatId = ADA)
        val counter = RecompositionCounter(clock = { composeRule.mainClock.currentTime })
        var shown by mutableStateOf(false)
        composeRule.setContent { if (shown) App() }
        counter.start()
        shown = true

        awaitMessage(ADA)

        assertListAfterChat(counter)
        assertOverList()
        awaitNode(hasText(SHARED_TEXT))
    }

    @Test
    fun `a chat over the list restored from saved state composes first, the list after its first frame`() {
        val restorationTester = StateRestorationTester(composeRule)
        chatToOpen = ChatToOpen(ADA)
        val counter = RecompositionCounter(clock = { composeRule.mainClock.currentTime })
        var shown by mutableStateOf(false)
        restorationTester.setContent { if (shown) App() }
        counter.start()
        shown = true
        awaitMessage(ADA)
        counter.reset()

        restorationTester.emulateSavedInstanceStateRestore()
        awaitMessage(ADA)

        assertListAfterChat(counter)
        assertOverList()
        pressBack()
        awaitRow(ADA_TITLE)
    }

    @Test
    fun `a notification's chat opens over the list on the Chats tab, from another tab`() {
        setApp()
        awaitRow(ADA_TITLE)
        composeRule.runOnUiThread { navController.navigateToTopLevelDestination(TopLevelDestination.Settings) }
        composeRule.waitForIdle()

        chatToOpen = ChatToOpen(GRACE)

        awaitMessage(GRACE)
        assertOverList()
        pressBack()
        awaitRow(GRACE_TITLE)
        tab(R.string.nav_chats).assertIsSelected()
    }

    @Test
    fun `a link from another app opens its chat over the list, above whatever was pushed`() {
        setApp()
        awaitRow(ADA_TITLE)
        composeRule.runOnUiThread { navController.navigate(ChatRoute(ADA)) }
        awaitMessage(ADA)

        composeRule.runOnUiThread {
            navController.openLinkTarget(LinkTarget.Chat(GRACE), fromOutside = true, onOpenSearch = {})
        }

        awaitMessage(GRACE)
        assertNoMessage(ADA)
        assertOverList()
        pressBack()
        awaitRow(GRACE_TITLE)
    }

    @Test
    fun `a link tapped in the app still pushes its chat`() {
        setApp()
        awaitRow(ADA_TITLE)

        composeRule.runOnUiThread {
            navController.openLinkTarget(LinkTarget.Chat(GRACE), fromOutside = false, onOpenSearch = {})
        }

        awaitMessage(GRACE)
        assertTrue(navController.currentDestination?.hasRoute<ChatRoute>() == true)
    }

    @Test
    fun `a share to a chat from another app opens it over the list, the share in its composer`() {
        hiltRule.inject()
        setApp()
        awaitRow(ADA_TITLE)

        composeRule.runOnUiThread {
            navController.openShare(SharedContent(FormattedText(SHARED_TEXT, persistentListOf())), ADA, shares, true)
        }

        awaitMessage(ADA)
        assertOverList()
        awaitNode(hasText(SHARED_TEXT))
    }

    @Test
    @Config(qualifiers = EXPANDED)
    fun `on an expanded window a notification's chat shows beside the list`() {
        setApp()
        awaitRow(ADA_TITLE)

        chatToOpen = ChatToOpen(GRACE)

        awaitMessage(GRACE)
        row(ADA_TITLE).assertIsDisplayed()
        assertOnlyChatsTab()
    }

    @Test
    fun `a notification's chat over the list survives saved state restoration, at its message`() {
        val restorationTester = StateRestorationTester(composeRule)
        chatToOpen = ChatToOpen(GRACE, ChatsScript.olderMessageOf(GRACE).id)
        restorationTester.setContent { App() }
        awaitMessage(GRACE)

        restorationTester.emulateSavedInstanceStateRestore()

        awaitMessage(GRACE)
        assertOverList()
        pressBack()
        awaitRow(GRACE_TITLE)
        assertNoMessage(GRACE)
    }

    private fun setApp() = composeRule.setContent { App() }

    /** [counter] saw the conversation compose, then the chat list, in a later frame. */
    private fun assertListAfterChat(counter: RecompositionCounter) {
        composeRule.waitUntil(TIMEOUT_MILLIS) { counter.composedOwn.any { CHAT_LIST_PANE in it.name } }
        val chat = checkNotNull(counter.composedOwn.firstOrNull { CHAT_PANE in it.name }) { "no conversation composed" }
        val list = counter.composedOwn.first { CHAT_LIST_PANE in it.name }
        assertTrue("the list composed at ${list.time} ms, the conversation at ${chat.time} ms", list.time > chat.time)
    }

    @Composable
    private fun App() {
        PingogramTheme(dynamicColor = false) {
            PingogramApp(
                uiState = MainActivityUiState.SignedIn,
                navController = rememberNavController().also { navController = it },
                chatToOpen = chatToOpen,
                onChatOpened = { chatToOpen = null },
                shares = if (::shares.isInitialized) shares else null,
                shareToOpen = shareToOpen,
                onShareOpened = { shareToOpen = null },
            )
        }
    }

    /** The conversation shows over the list on the Chats tab: no row, no navigation bar, nothing pushed. */
    private fun assertOverList() {
        assertNoRows()
        composeRule.onAllNodes(isSelectable() and hasText(string(R.string.nav_chats))).assertCountEquals(0)
        assertOnlyChatsTab()
    }

    private fun assertOnlyChatsTab() {
        val destinations =
            navController.currentBackStack.value
                .map { it.destination }
                .filterNot { it is NavGraph }
        assertEquals(1, destinations.size)
        assertTrue(destinations.single().hasRoute<ChatsRoute>())
    }

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun assertNoRows() {
        composeRule
            .onAllNodes(
                hasContentDescription(GRACE_TITLE, substring = true) and hasClickAction(),
            ).assertCountEquals(0)
    }

    private fun assertNoMessage(chatId: Long) {
        composeRule
            .onAllNodes(hasContentDescription(ChatsScript.olderMessage.getValue(chatId), substring = true))
            .assertCountEquals(0)
    }

    private fun row(title: String): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(title, substring = true) and hasClickAction())

    private fun awaitRow(title: String) = awaitNode(hasContentDescription(title, substring = true) and hasClickAction())

    private fun awaitMessage(chatId: Long) =
        awaitNode(hasContentDescription(ChatsScript.olderMessage.getValue(chatId), substring = true))

    private fun awaitNode(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(matcher).assertIsDisplayed()
    }

    private fun tab(
        @StringRes label: Int,
    ): SemanticsNodeInteraction =
        composeRule.onNode((hasText(string(label)) or hasContentDescription(string(label))) and isSelectable())

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val SHARED_TEXT = "Shared from another app"

        const val CHAT_PANE = "feature.chat.navigation.ChatNavigationKt.ChatPane"
        const val CHAT_LIST_PANE = "feature.chats.navigation.ChatsNavigationKt.ChatListPane"
    }
}

private const val EXPANDED = "w840dp-h891dp-xxhdpi"
private const val COMPACT = "w411dp-h891dp-xxhdpi"
