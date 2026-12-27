package dev.kyralabs.pingogram.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Two openings of the Chats tab's pane at the same chat: moved content is keyed from its own root, so only the
 * [opening][PaneConversationArgs.opening] tells the saved state of the one from the other's.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w840dp-h891dp-xxhdpi")
class PaneConversationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val tdlib = FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    private lateinit var script: ForumScript
    private val restoration = StateRestorationTester(composeRule)
    private val counter = RecompositionCounter()

    /** The openings composed, the one that leaves first. */
    private var openings by mutableStateOf(emptyList<Int>())

    @Test
    fun `saved while the closed one still leaves, the next opening gets none of the topics opened in that one`() {
        openTheTopic()

        openings = listOf(0, 1)
        await(rowOf(GENERAL))
        // The closed one is gone by the time the app is there again.
        composeRule.runOnIdle { closed = 0 }
        restoration.emulateSavedInstanceStateRestore()

        await(rowOf(GENERAL))
        assertFalse(composeRule.onAllNodes(composer).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `the topic opened in it is there again after its own state was saved`() {
        openTheTopic()

        restoration.emulateSavedInstanceStateRestore()

        await(composer)
    }

    @Test
    fun `composed again with the same arguments, it composes nothing`() {
        openTheTopic()
        awaitRest()

        composeRule.runOnIdle { caller++ }
        composeRule.waitForIdle()

        val recomposed = counter.recomposedOwnFunctions
        assertTrue("The caller composed: $recomposed", recomposed.any { "Openings" in it })
        assertEquals(emptyList<String>(), recomposed.filterNot { "Openings" in it })
    }

    /** Shows the forum's topics and opens one. */
    private fun openTheTopic() {
        script = ForumScript(tdlib)
        restoration.setContent { PingogramTheme(dynamicColor = false) { Openings() } }
        composeRule.waitForIdle()
        counter.start()
        openings = listOf(0)
        composeRule.waitForIdle()
        // The repositories, made with the content, hear of the chats as TDLib loads them.
        runBlocking { tdlib.send(TdApi.LoadChats(TdApi.ChatListMain(), 1)) }
        click(rowOf(ForumScript.TOPIC_NAME))
        await(composer)
    }

    /** The opening that is composed no more once the state is restored; not a state, so saving comes first. */
    private var closed: Int? = null

    /** Read by what calls the conversation, to compose it again. */
    private var caller by mutableIntStateOf(0)

    @Composable
    private fun Openings() {
        caller
        val conversation = rememberPaneConversation()
        Row {
            openings.filter { it != closed }.forEach { opening -> conversation(args(opening)) }
        }
    }

    private fun args(opening: Int) =
        PaneConversationArgs(
            opening = opening,
            chatId = ForumScript.FORUM,
            messageId = null,
            topicId = null,
            savedMessages = false,
            onBack = NOTHING,
            onLeft = NOTHING,
            links = LINKS,
            modifier = Modifier.width(400.dp),
        )

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performClick()
    }

    /** Waits for [matcher]: the screens get their state from background dispatchers. */
    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} shows", TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }

    /**
     * Waits until the topic has loaded and read all its messages, as its message field shows before them, and then
     * until the screen has drawn the last of it.
     */
    private fun awaitRest() {
        composeRule.waitUntil("the topic has loaded", TIMEOUT_MILLIS) {
            composeRule.waitForIdle()
            script.isTopicLoaded && script.unreadInTopic == 0
        }
        composeRule.waitUntil("the topic is at rest", TIMEOUT_MILLIS) {
            counter.reset()
            Thread.sleep(REST_MILLIS)
            composeRule.waitForIdle()
            counter.recomposedOwnFunctions.isEmpty()
        }
    }

    private fun rowOf(topic: String) = hasContentDescription(topic, substring = true) and hasClickAction()

    /** Only a topic's conversation has one: the forum itself shows its topics. */
    private val composer = hasSetTextAction()

    private companion object {
        const val GENERAL = "General"
        const val TIMEOUT_MILLIS = 10_000L

        /** Real time, longer than an answer takes to reach the screen: its state comes from other threads. */
        const val REST_MILLIS = 100L
        val NOTHING = {}
        val LINKS =
            PaneConversationArgs.Links(
                onOpenMedia = { _, _ -> },
                onOpenChat = {},
                onOpenMessage = { _, _ -> },
                onOpenProfile = {},
                onOpenChatInfo = {},
                onOpenScheduledMessages = {},
                onOpenWallpaper = null,
                onOpenMiniApp = null,
            )
    }
}
