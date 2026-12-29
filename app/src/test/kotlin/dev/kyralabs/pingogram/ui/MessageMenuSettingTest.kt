package dev.kyralabs.pingogram.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.domain.model.LinkTarget
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import dev.kyralabs.pingogram.core.navigation.PinnedMessagesRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.navigation.openLinkTarget
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import javax.inject.Inject
import dev.kyralabs.pingogram.feature.chat.R as ChatR

/**
 * Settings → Chats → "Message menu" (`REQUIREMENTS.md` FR-C6) in the app itself: an open conversation and its page of
 * pinned messages follow it from the next tap on.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MessageMenuSettingTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    private val pinned =
        ChatsScript.olderMessageOf(ADA).let { older ->
            TdApi.Message().apply {
                id = older.id
                chatId = older.chatId
                senderId = older.senderId
                date = older.date
                content = older.content
                authorSignature = older.authorSignature
                isPinned = true
            }
        }

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { tdlib ->
            ChatsScript.install(tdlib)
            tdlib.on(TdApi.GetMessageProperties::class, TdResult.Success(TdApi.MessageProperties()))
            tdlib.on(
                TdApi.SearchChatMessages::class,
                TdResult.Success(TdApi.FoundChatMessages(1, arrayOf(pinned), 0)),
            )
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Inject
    lateinit var settings: MessageMenuSettingsRepository

    private lateinit var navController: NavHostController

    private val message = hasText(ChatsScript.olderMessage.getValue(ADA))
    private val floatingMenu = hasContentDescription(string(ChatR.string.message_actions_close))
    private val more = hasText(string(ChatR.string.message_actions_more))
    private val copy = hasText(string(ChatR.string.message_action_copy))

    @Test
    fun `an open conversation opens a message's actions from the bottom as soon as the setting says so`() {
        setApp()
        composeRule.runOnUiThread {
            navController.openLinkTarget(LinkTarget.Chat(ADA), fromOutside = false, onOpenSearch = {})
        }

        opensWhereTheSettingSays()
    }

    @Test
    fun `an open page of pinned messages opens a message's actions from the bottom as soon as the setting says so`() {
        setApp()
        composeRule.runOnUiThread { navController.navigate(PinnedMessagesRoute(ADA)) }

        opensWhereTheSettingSays()
    }

    @Test
    fun `an open conversation has what is switched off under More as soon as the setting says so`() {
        letCopyAndPin()
        setApp()
        composeRule.runOnUiThread {
            navController.openLinkTarget(LinkTarget.Chat(ADA), fromOutside = false, onOpenSearch = {})
        }

        switchOffCopyingAndPinning()
        tapMessage()

        await("the sheet") { exists(more) }
        assertFalse(exists(copy))
    }

    @Test
    fun `among the pinned messages, unpinning shows also while pinning is switched off`() {
        letCopyAndPin()
        setApp()
        composeRule.runOnUiThread { navController.navigate(PinnedMessagesRoute(ADA)) }

        switchOffCopyingAndPinning()
        tapMessage()

        await("the sheet") { exists(more) }
        assertFalse(exists(copy))
        assertTrue(exists(hasText(string(ChatR.string.message_action_unpin))))
    }

    private fun letCopyAndPin() {
        val properties = TdApi.MessageProperties()
        properties.canBeSaved = true
        properties.canBePinned = true
        tdlib.on(TdApi.GetMessageProperties::class, TdResult.Success(properties))
    }

    private fun switchOffCopyingAndPinning() {
        await("the message") { exists(message) }
        runBlocking {
            settings.setStyle(MessageMenuStyle.FromBottom)
            settings.setShown(MessageMenuItem.Copy, shown = false)
            settings.setShown(MessageMenuItem.Pin, shown = false)
        }
        composeRule.waitForIdle()
    }

    private fun opensWhereTheSettingSays() {
        tapMessage()
        await("the menu next to the message") { exists(floatingMenu) }
        assertFalse(exists(isDialog()))
        composeRule.onNode(floatingMenu).performSemanticsAction(SemanticsActions.OnClick)
        await("the menu is closed") { !exists(floatingMenu) }

        runBlocking { settings.setStyle(MessageMenuStyle.FromBottom) }
        composeRule.waitForIdle()
        tapMessage()
        await("the sheet") { exists(isDialog()) }
        assertFalse(exists(floatingMenu))
    }

    private fun setApp() {
        hiltRule.inject()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(
                    uiState = MainActivityUiState.SignedIn,
                    navController = rememberNavController().also { navController = it },
                )
            }
        }
        await("the chats") { exists(hasContentDescription(ChatsScript.ADA_TITLE, substring = true)) }
    }

    private fun tapMessage() {
        await("the message") { exists(message) }
        composeRule.onNode(message, useUnmergedTree = true).performClick()
    }

    private fun exists(matcher: SemanticsMatcher) =
        composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** The screens' state comes from a background dispatcher. */
    private fun await(
        what: String,
        condition: () -> Boolean,
    ) = composeRule.waitUntil(what, TIMEOUT_MILLIS) {
        composeRule.waitForIdle()
        condition()
    }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
