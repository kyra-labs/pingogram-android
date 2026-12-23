package dev.kyralabs.pingogram.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A folder whose chats change while its tab shows, e.g. on another device (FR-L2): the chat list runs its real view
 * model and repositories on a [FakeTdlibClient] that sends the updates TDLib does when a folder of chats in the main
 * list gets its first archived chat and the archive is not loaded. TDLib then takes the place of every chat of the
 * folder away and gives them again, with the new one's, only once `loadChats` is called for the folder.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ChatListFolderChangeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    /** Once the folder is edited, TDLib answers its next `loadChats` when this completes. */
    private val archiveLoaded = CompletableDeferred<Unit>()
    private val isEdited = AtomicBoolean(false)

    private val tdlib =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).apply {
            val isAnnounced = AtomicBoolean(false)
            on(TdApi.LoadChats::class) { request ->
                when {
                    isAnnounced.compareAndSet(false, true) -> {
                        emit(folders())
                        listOf(ADA, GRACE, ALAN).forEach { announce(it) }
                        TdResult.Success(TdApi.Ok())
                    }

                    request.chatList is TdApi.ChatListFolder && isEdited.compareAndSet(true, false) -> {
                        archiveLoaded.await()
                        ORDERS.forEach { (id, order) -> emit(TdApi.UpdateChatPosition(id, inFolder(order))) }
                        TdResult.Success(TdApi.Ok())
                    }

                    // TDLib's answer once a chat list is loaded completely.
                    else -> {
                        TdResult.Failure(TdError(404, "Not Found"))
                    }
                }
            }
        }

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @Test
    fun `an archived chat added to the folder on another device shows there, and the others stay meanwhile`() {
        setApp()
        await { exists(folderTab) }
        composeRule.onNode(folderTab).performClick()
        await { exists(row(ADA)) && exists(row(GRACE)) }

        addArchivedChatElsewhere()

        composeRule.waitForIdle()
        assertTrue("the chats already there stay", exists(row(ADA)) && exists(row(GRACE)))
        archiveLoaded.complete(Unit)
        await { exists(row(ALAN)) }
        assertTrue("the chats already there stay", exists(row(ADA)) && exists(row(GRACE)))
    }

    /** What TDLib sends when another device adds Alan's chat to the folder. */
    private fun addArchivedChatElsewhere() =
        runBlocking {
            isEdited.set(true)
            tdlib.emit(TdApi.UpdateChatAddedToList(ALAN, TdApi.ChatListFolder(FOLDER_ID)))
            listOf(ADA, GRACE).forEach { tdlib.emit(TdApi.UpdateChatPosition(it, inFolder(order = 0))) }
            tdlib.emit(folders())
        }

    private fun folders() = TdApiFixtures.updateChatFolders(TdApiFixtures.chatFolderInfo(FOLDER_ID, FOLDER_TITLE))

    /** Announces a chat: Alan's in the archive, which is not loaded, so without a place; the others in both lists. */
    private suspend fun FakeTdlibClient.announce(id: Long) {
        val (first, last) = TITLES.getValue(id).split(" ")
        emit(TdApiFixtures.updateUser(TdApiFixtures.user(id = id, firstName = first, lastName = last)))
        val order = ORDERS.getValue(id)
        val chat =
            TdApiFixtures.chat(
                id = id,
                type = TdApi.ChatTypePrivate(id),
                title = TITLES.getValue(id),
                lastMessage =
                    TdApiFixtures.message(
                        id = id,
                        chatId = id,
                        sender = TdApi.MessageSenderUser(id),
                        content = TdApiFixtures.messageText("Hello"),
                    ),
                positions =
                    if (id == ALAN) {
                        emptyArray()
                    } else {
                        arrayOf(TdApiFixtures.chatPosition(order = order), inFolder(order))
                    },
            )
        if (id == ALAN) chat.chatLists = arrayOf(TdApi.ChatListArchive())
        emit(TdApiFixtures.updateNewChat(chat))
    }

    private fun inFolder(order: Long) = TdApiFixtures.chatPosition(TdApi.ChatListFolder(FOLDER_ID), order)

    private fun setApp() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(uiState = MainActivityUiState.SignedIn, navController = rememberNavController())
            }
        }
    }

    private val folderTab = hasContentDescription(FOLDER_TITLE) and hasClickAction()

    /** A chat's row: its description starts with its title. */
    private fun row(id: Long) =
        SemanticsMatcher("row of ${TITLES.getValue(id)}") { node ->
            node.config
                .getOrNull(SemanticsProperties.ContentDescription)
                .orEmpty()
                .any { it.startsWith("${TITLES.getValue(id)},") }
        } and hasClickAction()

    private fun exists(matcher: SemanticsMatcher) = composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** The lists get their state from a background dispatcher. */
    private fun await(condition: () -> Boolean) {
        composeRule.waitUntil(TIMEOUT_MILLIS, condition)
        composeRule.waitForIdle()
    }

    private companion object {
        const val ADA = 101L
        const val GRACE = 102L
        const val ALAN = 103L
        val TITLES = mapOf(ADA to "Ada Lovelace", GRACE to "Grace Hopper", ALAN to "Alan Turing")
        val ORDERS = mapOf(ADA to 3L, GRACE to 2L, ALAN to 1L)

        const val FOLDER_ID = 1
        const val FOLDER_TITLE = "Work"
        const val TIMEOUT_MILLIS = 5_000L
    }
}
