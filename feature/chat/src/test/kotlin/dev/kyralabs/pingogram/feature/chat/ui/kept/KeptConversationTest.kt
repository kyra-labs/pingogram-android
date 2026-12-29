package dev.kyralabs.pingogram.feature.chat.ui.kept

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ME
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.window
import dev.kyralabs.pingogram.feature.chat.ui.ChatStartedEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModel
import dev.kyralabs.pingogram.feature.chat.ui.ChatViewModelHarness
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.CAMERA_FILE
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.photo
import dev.kyralabs.pingogram.feature.chat.ui.rememberConversationViewModelStoreOwner
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

/**
 * A place that shows one conversation after another, as the Chats tab's pane and a conversation's tabs do: what the
 * attach menu held is there again after Android destroyed the activity, or after the app lock or a page covered the
 * place, unless the state no longer holds; its files then go.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class KeptConversationTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    /** Runs the frames of the activities the test starts itself. */
    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val testScope = TestScope()
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var navController: NavHostController

    /** The chat the place shows; null for none. */
    private var open by mutableStateOf<Long?>(PRIVATE_CHAT)
    private var isAppLocked by mutableStateOf(false)

    /** Whether the chat is on its way out, the place being [OTHER_CHAT]'s already. */
    private var isLeaving by mutableStateOf(false)

    /** The account the screens show. */
    private var account = 0

    /** The conversations inside the one of the chat, as its tabs: null for a chat without. */
    private var tabs by mutableStateOf<Tabs?>(null)

    /** The view model of the conversation on screen; null while the passcode is in its place. */
    private var shown: ChatViewModel? = null

    @Before
    fun listTheChats() {
        chats.setChats(listed(PRIVATE_CHAT), listed(OTHER_CHAT))
        chats.onAbilities = { Outcome.Failure(DomainError.NotFound) }
        messages.setHistory(PRIVATE_CHAT, history(message(1)))
        messages.setHistory(OTHER_CHAT, history(message(1, chatId = OTHER_CHAT)))
    }

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `after Android destroyed the activity a picked photo is there again, and goes once the user leaves`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed()
        assertPhotoIsKept()

        open(null)
        assertEquals(listOf(photo("a")), attachments.discarded)
    }

    @Test
    fun `it is there again after a second time, and after the app only went to the background`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed()
        goToBackgroundAndBack()
        comeBackAfterDestroyed()

        assertPhotoIsKept()
    }

    @Test
    fun `the camera's file waits for its photo`() {
        show()
        tell(ChatEvent.TakePhoto)

        comeBackAfterDestroyed()
        assertTrue(attachments.discardedCameraFiles.isEmpty())
        tell(ChatEvent.PhotoTaken(taken = true))

        assertEquals(listOf(CAMERA_FILE), attachments.preparedCameraPhotos)
    }

    @Test
    fun `the activity created anew for another language keeps the view model`() {
        show()
        pickPhoto()
        val before = shown

        activity.recreate()
        compose()

        assertSame(before, shown)
        assertPhotoIsKept()
        open(null)
        assertEquals(listOf(photo("a")), attachments.discarded)
    }

    @Test
    fun `a stay in the background that destroys nothing keeps nothing once the user leaves the chat`() {
        show()
        pickPhoto()

        goToBackgroundAndBack()
        open(OTHER_CHAT)
        assertEquals(listOf(photo("a")), attachments.discarded)

        open(PRIVATE_CHAT)
        assertNull(shown().uiState.value.attachPreview)
    }

    @Test
    fun `behind the app lock and under a page it is kept too`() {
        show()
        pickPhoto()

        isAppLocked = true
        settle()
        isAppLocked = false
        settle()
        assertPhotoIsKept()

        go(PAGE)
        back()
        assertPhotoIsKept()
    }

    @Test
    fun `another chat opened behind the app lock takes its place, and its files go`() {
        show()
        pickPhoto()

        isAppLocked = true
        settle()
        open(OTHER_CHAT)
        assertTrue(attachments.discarded.isEmpty())
        isAppLocked = false
        settle()

        assertEquals(listOf(photo("a")), attachments.discarded)
        open(PRIVATE_CHAT)
        assertNull(shown().uiState.value.attachPreview)
    }

    @Test
    fun `another chat opened before the screen starts again takes its place, and its files go`() {
        show()
        pickPhoto()

        // As a notification does: its chat shows once the state is saved, and before the app is back.
        activity.pause().stop().saveInstanceState(Bundle())
        open(OTHER_CHAT)
        activity.restart().start().resume()
        settle()

        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    @Test
    fun `a chat still on its way out as the app locks is not kept, and its files go`() {
        show()
        pickPhoto()

        isLeaving = true
        settle()
        isAppLocked = true
        settle()

        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    @Test
    fun `another chat opened once Android destroyed the activity takes its place, and its files go`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { open = OTHER_CHAT }

        assertEquals(listOf(photo("a")), attachments.discarded)
        assertNull(shown().uiState.value.attachPreview)
    }

    @Test
    fun `the poll's photo and the camera's file go the same way`() {
        show()
        tell(ChatEvent.OpenPoll, ChatEvent.PickPollPhoto("content://a"), ChatEvent.TakePhoto)

        comeBackAfterDestroyed { open = OTHER_CHAT }

        assertEquals(listOf(photo("a")), attachments.discarded)
        assertEquals(listOf(CAMERA_FILE), attachments.discardedCameraFiles)
    }

    @Test
    fun `however many chats were open, one is kept`() {
        show()
        pickPhoto()
        val one = savedKeys()

        repeat(TIMES) {
            open(OTHER_CHAT)
            open(PRIVATE_CHAT)
        }
        pickPhoto()

        assertEquals(one, savedKeys())
    }

    @Test
    fun `switched to another account meanwhile, the chat starts without it and its files go`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { account = 1 }

        assertStartsAfresh()
    }

    @Test
    fun `signed in as someone else meanwhile, the chat starts without it as soon as TDLib says who`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { users.myUserId.value = null }
        users.myUserId.value = ME + 1
        settle()

        assertStartsAfresh()
    }

    @Test
    fun `signed out once Android destroyed the activity, its files go with the chats`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed()
        signOut()

        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    @Test
    fun `signed out while a page covers the chat, also after a stay in the background, its files go`() {
        show()
        pickPhoto()
        go(PAGE)
        goToBackgroundAndBack()
        assertTrue(attachments.discarded.isEmpty())

        signOut()

        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    @Test
    fun `destroyed while a page covers the chat, it is there once the page closes`() {
        show()
        pickPhoto()
        go(PAGE)

        comeBackAfterDestroyed()
        back()

        assertPhotoIsKept()
    }

    @Test
    fun `locked meanwhile, the chat starts without it once unlocked, and its files are gone before`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { chatLock.lock(setOf(PRIVATE_CHAT)) }
        assertNull(shown)
        assertEquals(setOf(photo("a")), attachments.discarded.toSet())

        chatLock.setUnlocked(true)
        settle()
        assertStartsAfresh()
    }

    @Test
    fun `locked meanwhile, as the settings say only later, its files go all the same`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { chatLock = FakeChatLockRepository(known = false) }
        assertTrue(attachments.discarded.isEmpty())
        chatLock.lock(setOf(PRIVATE_CHAT))
        settle()

        assertNull(shown)
        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    @Test
    fun `a chat that locks again on screen keeps its photo until the user leaves it from the passcode`() {
        chatLock.lock(setOf(PRIVATE_CHAT))
        chatLock.setUnlocked(true)
        show()
        pickPhoto()

        chatLock.setUnlocked(false)
        settle()
        goToBackgroundAndBack()
        assertTrue(attachments.discarded.isEmpty())

        open(null)
        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    @Test
    fun `left or deleted meanwhile, the chat starts without it and its files go`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { chats.setChats(chat()) }

        assertStartsAfresh()
    }

    @Test
    fun `unknown to TDLib meanwhile, the chat starts without it and its files go`() {
        show()
        pickPhoto()

        comeBackAfterDestroyed { chats.setChats() }

        assertStartsAfresh()
    }

    @Test
    fun `a chat that never was in a list keeps it`() {
        chats.setChats(chat())
        show()
        pickPhoto()

        comeBackAfterDestroyed()

        assertPhotoIsKept()
    }

    @Test
    fun `after process death the list opens where it was`() {
        messages.answerAround(PRIVATE_CHAT, window(81L..130L))
        show()
        tell(ChatEvent.MessagesVisible(setOf(98, 99, 100)))

        // A new process remembers no conversation's place.
        comeBackAfterDestroyed { activeAccount = 1 }

        assertEquals("around:100", messages.loads.last())
    }

    @Test
    fun `a tab's photo is there again though all messages show until the tabs have loaded`() {
        tabs = Tabs(selected = TAB, shown = TAB)
        show()
        pickPhoto()

        comeBackAfterDestroyed { tabs = Tabs(selected = TAB, shown = null) }
        assertNull(shown().uiState.value.attachPreview)
        assertTrue(attachments.discarded.isEmpty())
        tabs = Tabs(selected = TAB, shown = TAB)
        settle()
        assertPhotoIsKept()

        tabs = Tabs(selected = null, shown = null)
        settle()
        assertEquals(listOf(photo("a")), attachments.discarded)
    }

    @Test
    fun `a tab's photo goes with the chat it is in`() {
        tabs = Tabs(selected = TAB, shown = TAB)
        show()
        pickPhoto()

        comeBackAfterDestroyed { open = OTHER_CHAT }

        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    private fun listed(id: Long) = chat(id).copy(lists = persistentSetOf(ChatListType.Main))

    private fun shown(): ChatViewModel = checkNotNull(shown) { "No conversation on screen" }

    private fun assertPhotoIsKept() {
        assertTrue("Deleted: ${attachments.discarded}", attachments.discarded.isEmpty())
        assertEquals(
            listOf(photo("a")),
            shown()
                .uiState.value.attachPreview
                ?.attachments,
        )
    }

    private fun assertStartsAfresh() {
        assertNull(shown().uiState.value.attachPreview)
        assertEquals(setOf(photo("a")), attachments.discarded.toSet())
    }

    private fun pickPhoto() = tell(ChatEvent.AttachMedia(listOf("content://a")))

    private fun open(chatId: Long?) {
        open = chatId
        settle()
    }

    private fun go(page: String) {
        composeRule.runOnUiThread { navController.navigate(page) }
        settle()
    }

    private fun back() {
        composeRule.runOnUiThread { navController.popBackStack() }
        settle()
    }

    /** The login takes the place of every page, as the app's own navigation does. */
    private fun signOut() {
        composeRule.runOnUiThread { navController.navigate(LOGIN) { popUpTo(0) { inclusive = true } } }
        settle()
    }

    private fun goToBackgroundAndBack() {
        activity.pause().stop().saveInstanceState(Bundle())
        activity.restart().start().resume()
        settle()
    }

    /** Android destroys the activity in the background, not finishing it; [meanwhile], the user opens the app again. */
    private fun comeBackAfterDestroyed(meanwhile: () -> Unit = {}) {
        val before = shown
        val live = Bundle()
        activity.pause().stop().saveInstanceState(live)
        val savedState = live.parcelled()
        assertFalse(activity.get().isFinishing)
        activity.destroy()
        settle()
        shown = null
        meanwhile()
        show(savedState)
        assertNotSame("The same view model", before, shown)
    }

    /** This state as Android hands it to the next activity: a copy, which shares nothing with the one destroyed. */
    private fun Bundle.parcelled(): Bundle {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(this)
            parcel.setDataPosition(0)
            return checkNotNull(parcel.readBundle(javaClass.classLoader))
        } finally {
            parcel.recycle()
        }
    }

    /** What the activity saves, by its keys, however deep. */
    private fun savedKeys(): Int {
        val savedState = Bundle()
        activity.pause().stop().saveInstanceState(savedState)
        activity.restart().start().resume()
        settle()
        return keysIn(savedState)
    }

    @Suppress("DEPRECATION") // Bundle.get: whatever is there.
    private fun keysIn(bundle: Bundle): Int =
        bundle.keySet().sumOf { key -> 1 + ((bundle.get(key) as? Bundle)?.let(::keysIn) ?: 0) }

    private fun show(savedState: Bundle? = null) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java)
        if (savedState == null) activity.setup() else activity.setup(savedState)
        compose()
    }

    private fun compose() {
        activity.get().setContent { App() }
        settle()
    }

    @Composable
    private fun App() {
        val saved = rememberSaveableStateHolder()
        if (!isAppLocked) saved.SaveableStateProvider("app") { Pages() }
    }

    @Composable
    private fun Pages() {
        navController = rememberNavController()
        NavHost(navController, startDestination = CHATS) {
            composable(CHATS) { open?.let { Pane(it) } }
            composable(PAGE) {}
            composable(LOGIN) {}
        }
    }

    /** The place, which keeps the state outside of what it composes for each chat, as `ChatPane` does. */
    @Composable
    private fun Pane(chatId: Long) {
        val kept = kept()
        val place = ConversationPlace(chatId, "")
        val target = if (isLeaving) ConversationPlace(OTHER_CHAT, "") else place
        SideEffect { kept.show(target) }
        key(chatId) {
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(kept, place),
            ) {
                val hidden by chatLock.hiddenChatIds.collectAsState()
                val isHidden = hidden?.contains(chatId) ?: true
                if (isHidden) SideEffect { shown = null } else ConversationOrTabs(chatId)
            }
        }
    }

    @Composable
    private fun ConversationOrTabs(chatId: Long) {
        val tabs = tabs
        if (tabs == null || chatId != PRIVATE_CHAT) {
            Conversation(chatId)
            return
        }
        val kept = kept()
        SideEffect { kept.show(ConversationPlace(chatId, "${tabs.selected}")) }
        key(tabs.shown) {
            val place = ConversationPlace(chatId, "${tabs.shown}")
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(kept, place),
            ) {
                Conversation(chatId)
            }
        }
    }

    @Composable
    private fun kept() =
        rememberKeptConversation(
            viewModel(key = "kept") {
                KeptConversationViewModel(
                    createSavedStateHandle(),
                    attachments,
                    LeftConversationCheck(chats, chatLock, users, account),
                )
            },
        )

    @Composable
    private fun Conversation(chatId: Long) {
        val chat = viewModel { with(testScope) { viewModel(chatId, handle = createSavedStateHandle()) } }
        SideEffect { shown = chat }
        ChatStartedEffect(chat)
    }

    private fun tell(vararg events: ChatEvent) {
        events.forEach {
            shown().onEvent(it)
            settle()
        }
    }

    /** Lets the screen and the view model, whose state is made on the test's dispatcher, answer each other. */
    private fun settle() {
        repeat(ROUNDS) {
            testScope.runCurrent()
            composeRule.waitForIdle()
        }
    }

    /** The tab [selected], and the one [shown] until the tabs have loaded; null for all messages. */
    private data class Tabs(
        val selected: Long?,
        val shown: Long?,
    )

    private companion object {
        const val CHATS = "chats"
        const val PAGE = "page"
        const val LOGIN = "login"
        const val OTHER_CHAT = 900L
        const val TAB = 5L
        const val TIMES = 5
        const val ROUNDS = 3
    }
}
