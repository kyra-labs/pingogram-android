package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.PRIVATE_CHAT
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.CAMERA_FILE
import dev.kyralabs.pingogram.feature.chat.ui.FakeAttachmentRepository.Companion.photo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController

/**
 * A conversation on a page of its own, whose activity Android destroys in the background as it does for memory: the
 * saved state brings back what the attach menu held, so its files stay. The user leaving the chat deletes them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ChatDestroyedByAndroidTest : ChatViewModelHarness() {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    /** Runs the frames of the activities the test starts itself. */
    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val testScope = TestScope()
    private lateinit var activity: ActivityController<ComponentActivity>
    private lateinit var navController: NavHostController

    /** The view model of the conversation on screen. */
    private lateinit var shown: ChatViewModel

    @After
    fun closeTheApp() {
        activity.pause().stop().destroy()
    }

    @Test
    fun `a picked photo is there again when the user is back, and goes once they leave the chat`() {
        openChat()
        tell(ChatEvent.AttachMedia(listOf("content://a")))

        comeBackAfterDestroyed()

        assertTrue("Deleted: ${attachments.discarded}", attachments.discarded.isEmpty())
        assertEquals(
            listOf(photo("a")),
            shown.uiState.value.attachPreview
                ?.attachments,
        )

        leaveChat()
        assertEquals(listOf(photo("a")), attachments.discarded)
    }

    @Test
    fun `the photo the camera app takes meanwhile joins the preview`() {
        openChat()
        tell(ChatEvent.TakePhoto)

        comeBackAfterDestroyed()
        assertTrue("Deleted: ${attachments.discardedCameraFiles}", attachments.discardedCameraFiles.isEmpty())
        tell(ChatEvent.PhotoTaken(taken = true))

        assertEquals(listOf(CAMERA_FILE), attachments.preparedCameraPhotos)
        assertEquals(
            listOf(photo("camera")),
            shown.uiState.value.attachPreview
                ?.attachments,
        )
    }

    @Test
    fun `a stay in the background that destroys nothing does not keep them once the user leaves the chat`() {
        openChat()
        tell(ChatEvent.AttachMedia(listOf("content://a")), ChatEvent.TakePhoto)

        activity.pause().stop().saveInstanceState(Bundle())
        activity.restart().start().resume()
        settle()
        assertTrue(attachments.discarded.isEmpty())
        leaveChat()

        assertEquals(listOf(photo("a")), attachments.discarded)
        assertEquals(listOf(CAMERA_FILE), attachments.discardedCameraFiles)
    }

    private fun openChat() {
        chats.setChats(chat())
        messages.setHistory(PRIVATE_CHAT, history(message(1)))
        show(savedState = null)
        navController.navigate(CHAT)
        settle()
    }

    private fun leaveChat() {
        navController.popBackStack()
        settle()
    }

    /** Android destroys the activity in the background, not finishing it, and the user opens the app again. */
    private fun comeBackAfterDestroyed() {
        val before = shown
        val savedState = Bundle()
        activity.pause().stop().saveInstanceState(savedState)
        assertFalse(activity.get().isFinishing)
        activity.destroy()
        settle()
        show(savedState)
        assertNotSame("The same view model", before, shown)
    }

    private fun show(savedState: Bundle?) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java)
        if (savedState == null) activity.setup() else activity.setup(savedState)
        activity.get().setContent { Pages() }
        settle()
    }

    @Composable
    private fun Pages() {
        navController = rememberNavController()
        NavHost(navController, startDestination = LIST) {
            composable(LIST) {}
            composable(CHAT) {
                val chat = viewModel { with(testScope) { viewModel(handle = createSavedStateHandle()) } }
                SideEffect { shown = chat }
                ChatStartedEffect(chat)
            }
        }
    }

    private fun tell(vararg events: ChatEvent) {
        events.forEach {
            shown.onEvent(it)
            settle()
        }
    }

    /** Lets the screen and the view model, whose state is made on the test's dispatcher, answer each other to the end. */
    private fun settle() {
        repeat(ROUNDS) {
            testScope.runCurrent()
            composeRule.waitForIdle()
        }
    }

    private companion object {
        const val LIST = "list"
        const val CHAT = "chat"
        const val ROUNDS = 3
    }
}
