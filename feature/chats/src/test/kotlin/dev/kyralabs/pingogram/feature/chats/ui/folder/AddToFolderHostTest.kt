package dev.kyralabs.pingogram.feature.chats.ui.folder

import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.data.repository.TdlibChatFolderRepository
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.feature.chats.ui.ChatListFixtures
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chats.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotTheme
import dev.kyralabs.pingogram.feature.chats.ui.ScreenshotVariant
import kotlinx.collections.immutable.persistentListOf
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the user reads after a tap on a folder, that the tap ends selection mode, and "Undo". */
@RunWith(RobolectricTestRunner::class)
class AddToFolderHostTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val client = FakeTdlibClient()
    private val chats =
        FakeChatRepository().apply {
            folderList.value = persistentListOf(ChatListFixtures.folder(1, "Work"))
            setChats(ChatListType.Main, *Array(3) { ChatListFixtures.chat(it + 1L) })
        }
    private var selectionEnded = 0

    @Test
    fun `a tap on a folder ends selection and says how many chats went there`() {
        client.on(TdApi.AddChatToList::class, TdResult.Success(TdApi.Ok()))

        choose(1, 2, 3)

        composeRule.onNodeWithText("Added 3 chats to Work").assertExists()
        assertEquals(1, selectionEnded)
    }

    @Test
    fun `one chat reads as one, and undo takes it out of the folder`() {
        client.on(TdApi.AddChatToList::class, TdResult.Success(TdApi.Ok()))
        choose(1)
        composeRule.onNodeWithText("Chat added to Work").assertExists()

        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()

        val folder = client.sentOf<TdApi.EditChatFolder>().single().folder
        assertEquals(listOf(9L), folder.includedChatIds.toList())
    }

    @Test
    fun `a folder that fills up says how many chats went there, and offers no Premium`() {
        client.on(TdApi.AddChatToList::class) {
            if (it.chatId == 1L) {
                TdResult.Success(TdApi.Ok())
            } else {
                TdResult.Failure(TdError(400, "The maximum number of included chats exceeded"))
            }
        }

        choose(1, 2)

        composeRule
            .onNodeWithText(
                "Added 1 of 2 chats to Work. The folder has as many chats as Telegram allows. Remove one first.",
            ).assertExists()
    }

    /** Selects [chatIds] and taps Work, which holds chat 1 when it is read for "Undo", and chat 9. */
    private fun choose(vararg chatIds: Long) {
        val lists = TdApi.ChatLists(arrayOf(TdApi.ChatListFolder(1)))
        client.on(TdApi.GetChatListsToAddChat::class, TdResult.Success(lists))
        client.on(TdApi.EditChatFolder::class, TdResult.Success(TdApiFixtures.chatFolderInfo(1)))
        client.on(TdApi.GetChatFolder::class, TdResult.Success(work()))
        val viewModel = AddToFolderViewModel(chats, TdlibChatFolderRepository(client), SavedStateHandle())
        composeRule.setContent {
            ScreenshotTheme(ScreenshotVariant.Light) {
                val snackbars = remember { SnackbarHostState() }
                AddToFolderHost(viewModel, snackbars, onEndSelection = { selectionEnded++ })
                SnackbarHost(snackbars)
            }
        }
        viewModel.onEvent(AddToFolderEvent.Open(chatIds.toSet()))
        composeRule.onNodeWithText("Work").performClick()
        composeRule.waitForIdle()
    }

    private fun work() =
        TdApi.ChatFolder().apply {
            name = TdApi.ChatFolderName(TdApi.FormattedText("Work", emptyArray()), false)
            colorId = -1
            pinnedChatIds = longArrayOf()
            includedChatIds = longArrayOf(9, 1)
            excludedChatIds = longArrayOf()
        }
}
