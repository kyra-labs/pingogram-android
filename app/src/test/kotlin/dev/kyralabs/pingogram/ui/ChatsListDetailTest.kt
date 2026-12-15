package dev.kyralabs.pingogram.ui

import androidx.activity.BackEventCompat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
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
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE
import dev.kyralabs.pingogram.ui.ChatsScript.GRACE_TITLE
import kotlinx.coroutines.runBlocking
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace
import dev.kyralabs.pingogram.feature.chat.R as ChatR
import dev.kyralabs.pingogram.feature.chats.R as ChatsR

/**
 * The Chats tab's list-detail layout ([ChatsListDetail]) in the app shell: on an expanded window a tap shows the chat
 * beside the list instead of pushing [ChatRoute]; on compact ones it opens over the list
 * (`docs/adr/0049-chat-list-under-the-conversation.md`), and Back composes nothing in the tab; resizing keeps the open
 * chat.
 * The chat list and the conversation run their real view models and repositories on a [FakeTdlibClient] bound with
 * Hilt, with the chats of [ChatsScript]. Window sizes other than the configured one come from a
 * [DeviceConfigurationOverride]; saved state restoration stands in for the activity that a resize recreates.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = EXPANDED)
class ChatsListDetailTest {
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

    private lateinit var navController: NavHostController
    private lateinit var inputModes: InputModeManager

    private val counter = RecompositionCounter()

    /** The window size the app sees; null for the configured one. */
    private var windowSize by mutableStateOf<DpSize?>(null)

    // Expanded

    @Test
    fun `with no chat open, the detail pane asks to select one`() {
        setApp()

        awaitRow(ADA_TITLE)
        text(R.string.chats_no_chat_selected_title).assertIsDisplayed()
        text(R.string.chats_no_chat_selected_body).assertIsDisplayed()
    }

    @Test
    fun `tapping a chat shows its conversation beside the list, without pushing it`() {
        setApp()
        awaitRow(ADA_TITLE)

        row(ADA_TITLE).performClick()

        awaitMessage(ADA)
        row(GRACE_TITLE).assertIsDisplayed()
        assertOnlyChatsTab()
        composeRule.onAllNodes(hasContentDescription(string(ChatR.string.chat_back))).assertCountEquals(0)
        composeRule.onAllNodes(hasText(string(R.string.chats_no_chat_selected_title))).assertCountEquals(0)
        assertEquals(listOf("+$ADA"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    fun `tapping another chat swaps the conversation and closes the first chat`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        row(GRACE_TITLE).performClick()

        awaitMessage(GRACE)
        assertNoMessage(ADA)
        assertOnlyChatsTab()
        assertEquals(listOf("+$ADA", "-$ADA", "+$GRACE"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    fun `tapping the open chat again keeps its conversation`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        row(ADA_TITLE).performClick()
        composeRule.waitForIdle()

        message(ADA).assertIsDisplayed()
        assertEquals(listOf("+$ADA"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    fun `the open chat's row reads as selected, and only it`() {
        setApp()
        awaitRow(ADA_TITLE)

        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        row(ADA_TITLE).assertIsSelected()
        row(GRACE_TITLE).assert(isMarkedSelected().not())
    }

    @Test
    fun `back closes the conversation, then leaves the app`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        pressBack()

        awaitText(R.string.chats_no_chat_selected_title)
        assertNoMessage(ADA)
        row(ADA_TITLE).assert(isMarkedSelected().not())
        assertEquals(listOf("+$ADA", "-$ADA"), ChatsScript.openAndClose(tdlib))
        pressBack()
        assertTrue("Back leaves the app", composeRule.activity.isFinishing)
    }

    @Test
    fun `selection mode in the list leaves the open conversation alone`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        row(GRACE_TITLE).performTouchInput { longClick() }

        awaitNode(hasContentDescription(GRACE_TITLE, substring = true) and isChecked())
        message(ADA).assertIsDisplayed()
        // Back leaves selection mode first, and only that.
        pressBack()
        awaitNode(hasContentDescription(GRACE_TITLE, substring = true) and hasClickAction() and isChecked().not())
        message(ADA).assertIsDisplayed()
        row(ADA_TITLE).assertIsSelected()
        assertEquals(listOf("+$ADA"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    fun `the open chat survives saved state restoration`() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { App() }
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        restorationTester.emulateSavedInstanceStateRestore()

        awaitMessage(ADA)
        row(ADA_TITLE).assertIsSelected()
    }

    // Resizing

    @Test
    fun `narrower, the open conversation covers the list, and back returns to the list`() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { App() }
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        // A resize recreates the activity.
        windowSize = COMPACT_SIZE
        restorationTester.emulateSavedInstanceStateRestore()

        awaitMessage(ADA)
        assertNoRows()
        assertNoNavigation()
        assertOnlyChatsTab()
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_back))).performClick()
        composeRule.waitForIdle()
        awaitRow(ADA_TITLE)
        assertNoMessage(ADA)
        tab(R.string.nav_chats).assertIsSelected()
        // Restored in the detail pane, the chat then moves over the list: closed there, opened again over it.
        assertEquals(
            listOf("+$ADA", "-$ADA", "+$ADA", "-$ADA", "+$ADA", "-$ADA"),
            ChatsScript.openAndClose(tdlib),
        )
    }

    @Test
    fun `wider again, both panes show the open chat`() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { App() }
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        windowSize = COMPACT_SIZE
        restorationTester.emulateSavedInstanceStateRestore()
        awaitMessage(ADA)

        windowSize = null
        restorationTester.emulateSavedInstanceStateRestore()

        awaitMessage(ADA)
        row(ADA_TITLE).assertIsSelected()
        composeRule.onAllNodes(hasContentDescription(string(ChatR.string.chat_back))).assertCountEquals(0)
    }

    @Test
    fun `resized in place, the panes follow the window`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        // Without crossing a size threshold of the app's resources, a resize keeps the activity.
        windowSize = COMPACT_SIZE
        // The conversation over the list is a new one, its messages loaded again.
        awaitMessage(ADA)
        assertNoRows()
        assertNoNavigation()
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_back))).performClick()
        composeRule.waitForIdle()
        awaitRow(ADA_TITLE)
        assertNoMessage(ADA)
        windowSize = null
        composeRule.waitForIdle()
        text(R.string.chats_no_chat_selected_title).assertIsDisplayed()
        row(ADA_TITLE).assertIsDisplayed()
    }

    @Test
    fun `narrower in place, the open conversation covers the list, and back composes nothing in the tab`() {
        var shown by mutableStateOf(false)
        composeRule.setContent { if (shown) App() }
        counter.start()
        shown = true
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        // The header's values are computed off the main thread and paced (one change every 250 ms), so on a slow
        // machine one can still be on its way. Once the conversation covers the list, the header stops collecting
        // and would take it up in Back's frames: it must land while the header is still in view.
        awaitSettled()

        windowSize = COMPACT_SIZE
        awaitMessage(ADA)
        assertNoRows()
        assertNoNavigation()
        awaitSettled()
        composeRule.mainClock.autoAdvance = false
        counter.reset()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        val composed =
            (0 until BACK_FRAMES).flatMap {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                counter.recomposedOwn.also { counter.reset() }
            }

        // The list stayed composed under the conversation, so Back composes nothing in the tab.
        assertEquals("the tab composed", emptyList<String>(), composed.filter { name -> TAB.any { it in name } })
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        awaitRow(ADA_TITLE)
        assertNoMessage(ADA)
        assertOnlyChatsTab()
    }

    // Compact

    @Test
    @Config(qualifiers = COMPACT)
    fun `on a compact window a tap opens the conversation over the list, without pushing it`() {
        setApp()
        awaitRow(ADA_TITLE)

        row(ADA_TITLE).performClick()

        awaitMessage(ADA)
        assertOnlyChatsTab()
        assertNoRows()
        assertNoNavigation()
        assertEquals(listOf("+$ADA"), ChatsScript.openAndClose(tdlib))
        composeRule.onNode(hasContentDescription(string(ChatR.string.chat_back))).performClick()
        composeRule.waitForIdle()
        awaitRow(ADA_TITLE)
        assertOnlyChatsTab()
        tab(R.string.nav_chats).assertIsSelected()
    }

    @Test
    @Config(qualifiers = MEDIUM)
    fun `on a medium window a tap opens the conversation over the list too`() {
        setApp()
        awaitRow(ADA_TITLE)

        row(ADA_TITLE).performClick()

        awaitMessage(ADA)
        assertOnlyChatsTab()
        assertNoRows()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `back from a conversation over the list composes nothing in the tab, and no row moves`() {
        // Counting from before the app's first composition, so a composable composing again even once is counted.
        var shown by mutableStateOf(false)
        composeRule.setContent { if (shown) App() }
        counter.start()
        shown = true
        awaitRow(GRACE_TITLE)
        awaitSettled()
        val before = listOf(ADA_TITLE, GRACE_TITLE).associateWith(::placeInList)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        composeRule.mainClock.autoAdvance = false
        counter.reset()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        val composed =
            (0 until BACK_FRAMES).flatMap { frame ->
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                // From the first frame of Back the rows are there, where they were before the chat opened.
                before.forEach { (title, place) -> assertEquals("$title in frame $frame", place, placeInList(title)) }
                counter.recomposedOwn.map { "$frame:$it" }.also { counter.reset() }
            }

        // The layer pair follows the chat closing (as MediaViewerTransitionTest counts); the tab under it does not.
        assertTrue("nothing composed: $composed", composed.any { LAYER_PAIR in it })
        assertEquals("the tab composed", emptyList<String>(), composed.filter { name -> TAB.any { it in name } })
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertNoMessage(ADA)
        tab(R.string.nav_chats).assertIsSelected()
        assertOnlyChatsTab()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `while a conversation covers the list, a message in another chat composes nothing in the tab`() {
        var shown by mutableStateOf(false)
        composeRule.setContent { if (shown) App() }
        counter.start()
        shown = true
        awaitRow(GRACE_TITLE)
        awaitSettled()
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        awaitSettled()
        counter.reset()

        val message =
            TdApiFixtures.message(
                id = NEW_MESSAGE,
                chatId = GRACE,
                content = TdApiFixtures.messageText(NEW_TEXT),
            )
        runBlocking {
            tdlib.emit(TdApi.UpdateChatLastMessage(GRACE, message, arrayOf(TdApiFixtures.chatPosition(order = 2))))
        }
        repeat(QUIET_ROUNDS) {
            Thread.sleep(QUIET_ROUND_MILLIS)
            composeRule.waitForIdle()
        }

        // Its collections stop under the conversation, so nothing in it changes and its kept drawing stays as it is.
        assertEquals(
            "the tab composed",
            emptyList<String>(),
            counter.recomposedOwn.filter { name ->
                TAB.any {
                    it in
                        name
                }
            },
        )
        pressBack()
        awaitNode(hasContentDescription(NEW_TEXT, substring = true))
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `a second tap on a chat opening over the list is ignored`() {
        setApp()
        awaitRow(ADA_TITLE)

        row(ADA_TITLE).performTouchInput {
            click()
            advanceEventTime(SECOND_TAP_MILLIS)
            click()
        }

        awaitMessage(ADA)
        assertOnlyChatsTab()
        assertEquals(listOf("+$ADA"), ChatsScript.openAndClose(tdlib))
        pressBack()
        awaitRow(ADA_TITLE)
        assertNoMessage(ADA)
        assertEquals(listOf("+$ADA", "-$ADA"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `a conversation over the list survives saved state restoration, the list under it`() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { App() }
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        restorationTester.emulateSavedInstanceStateRestore()

        awaitMessage(ADA)
        assertOnlyChatsTab()
        assertNoRows()
        assertNoNavigation()
        pressBack()
        awaitRow(GRACE_TITLE)
        assertNoMessage(ADA)
        tab(R.string.nav_chats).assertIsSelected()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `back from a conversation over the list gives its row the focus`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)

        useKeyboard()
        pressBack()

        awaitRow(ADA_TITLE)
        row(ADA_TITLE).assertIsFocused()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `back gives the list the focus when the open chat left it`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        // Ada leaves the main list while her conversation covers it.
        runBlocking { tdlib.emit(TdApi.UpdateChatPosition(ADA, TdApiFixtures.chatPosition(order = 0))) }
        composeRule.waitForIdle()

        useKeyboard()
        pressBack()

        // Back shows the list as it was, Ada's row with it, and the list catches up with her leaving a moment later.
        awaitRow(GRACE_TITLE)
        awaitNoRow(ADA_TITLE)
        // The list takes it, which gives it to its first row, not to the header above.
        row(GRACE_TITLE).assertIsFocused()
        assertNoMessage(ADA)
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `a cancelled back gesture leaves the conversation over the list`() {
        setApp()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        useKeyboard()
        val focused = focusedNodes()

        val dispatcher = composeRule.activity.onBackPressedDispatcher
        composeRule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, BACK_PROGRESS, BackEventCompat.EDGE_LEFT))
        }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()

        message(ADA).assertIsDisplayed()
        assertNoRows()
        assertNoNavigation()
        assertEquals(focused, focusedNodes())
        // Back still closes the conversation, and gives its row the focus.
        pressBack()
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).assertIsFocused()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `back by the button closes the chat as the way back ends, and disposes of it in a later frame`() {
        openOverList(ADA)

        val frames = closeFrameByFrame(ADA, gesture = false)

        frames.assertLeftBeforeTeardown()
        assertNoMessage(ADA)
        assertEquals(listOf("+$ADA", "-$ADA"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `a back gesture closes the chat as the way back ends, and disposes of it in a later frame`() {
        openOverList(ADA)

        val frames = closeFrameByFrame(ADA, gesture = true)

        frames.assertLeftBeforeTeardown()
        assertNoMessage(ADA)
        assertEquals(listOf("+$ADA", "-$ADA"), ChatsScript.openAndClose(tdlib))
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `the chat tapped again before its teardown opens anew, and the closed one is never shown again`() {
        openOverList(ADA)
        closeUntilLeft(ADA)
        // A finger on the row holds the teardown; lifting it taps the row.
        row(ADA_TITLE).performTouchInput { down(center) }
        advanceFrames(HELD_FRAMES)
        val heldTeardowns = teardowns()

        row(ADA_TITLE).performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true

        awaitMessage(ADA)
        assertEquals(0, heldTeardowns)
        assertEquals(1, teardowns())
        // A new conversation opened the chat again; the closed one, stopped as it left, could not have.
        assertEquals(listOf("+$ADA", "-$ADA", "+$ADA"), ChatsScript.openAndClose(tdlib))
        assertOnlyChatsTab()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `restored while the closed chat waits for its teardown, the list shows and no conversation comes back`() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent { App() }
        awaitRow(ADA_TITLE)
        row(ADA_TITLE).performClick()
        awaitMessage(ADA)
        closeUntilLeft(ADA)
        composeRule.mainClock.autoAdvance = true

        restorationTester.emulateSavedInstanceStateRestore()

        awaitRow(GRACE_TITLE)
        assertNoMessage(ADA)
        assertEquals(listOf("+$ADA", "-$ADA"), ChatsScript.openAndClose(tdlib))
        tab(R.string.nav_chats).assertIsSelected()
    }

    @Test
    @Config(qualifiers = COMPACT)
    fun `a pushed conversation shows the chat of its route`() {
        setApp()
        awaitRow(ADA_TITLE)

        composeRule.runOnUiThread { navController.navigate(ChatRoute(chatId = GRACE)) }

        awaitMessage(GRACE)
        assertEquals(listOf("+$GRACE"), ChatsScript.openAndClose(tdlib))
    }

    private fun setApp() = composeRule.setContent { App() }

    private fun openOverList(chatId: Long) {
        setApp()
        awaitRow(ADA_TITLE)
        row(if (chatId == ADA) ADA_TITLE else GRACE_TITLE).performClick()
        awaitMessage(chatId)
    }

    /**
     * Closes the open chat [chatId] by the button or a committed back gesture, frame by frame until its conversation
     * has been disposed of: the frames in which TDLib heard it close, its view models were cleared and its teardown
     * ([CloseChatTrace.TEARDOWN]) ran.
     */
    private fun closeFrameByFrame(
        chatId: Long,
        gesture: Boolean,
    ): CloseFrames {
        val frames = CloseFrames()
        startClose(gesture)
        while (frames.tornDown == null) {
            check(frames.count < BACK_FRAMES) { "Not disposed of within $BACK_FRAMES frames: $frames" }
            advanceFrames(1)
            frames.count++
            if (frames.closed == null && "-$chatId" in ChatsScript.openAndClose(tdlib)) frames.closed = frames.count
            if (frames.cleared == null && VIEW_MODEL_CLEARED in ShadowTrace.getPreviousSections()) {
                frames.cleared = frames.count
            }
            if (teardowns() > 0) frames.tornDown = frames.count
        }
        composeRule.mainClock.autoAdvance = true
        return frames
    }

    /** Closes the open chat [chatId] by the button, frame by frame until TDLib hears it close as the way back ends. */
    private fun closeUntilLeft(chatId: Long) {
        startClose(gesture = false)
        var frames = 0
        while ("-$chatId" !in ChatsScript.openAndClose(tdlib)) {
            check(frames++ < BACK_FRAMES) { "$chatId never left" }
            advanceFrames(1)
        }
        assertEquals("Disposed of in the frame it left", 0, teardowns())
        assertTrue("View models cleared in the frame it left", VIEW_MODEL_CLEARED !in ShadowTrace.getPreviousSections())
    }

    private fun startClose(gesture: Boolean) {
        ShadowTrace.reset()
        composeRule.mainClock.autoAdvance = false
        val dispatcher = composeRule.activity.onBackPressedDispatcher
        composeRule.runOnUiThread {
            if (gesture) {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, BACK_PROGRESS, BackEventCompat.EDGE_LEFT))
            }
            dispatcher.onBackPressed()
        }
    }

    private fun advanceFrames(count: Int) {
        repeat(count) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.waitForIdle()
    }

    /** How many closed conversations have been disposed of since [startClose]. */
    private fun teardowns(): Int =
        ShadowTrace.getPreviousAsyncSections().count { it.sectionName == CloseChatTrace.TEARDOWN }

    /** The frames of a close ([closeFrameByFrame]), counted from Back. */
    private data class CloseFrames(
        var count: Int = 0,
        var closed: Int? = null,
        var cleared: Int? = null,
        var tornDown: Int? = null,
    ) {
        /**
         * The chat closed in a frame before the one that disposed of it, and its view models were cleared after that
         * frame, in a message of their own that runs before the next one here.
         */
        fun assertLeftBeforeTeardown() {
            val tornDown = checkNotNull(tornDown)
            assertTrue("Closed in TDLib late: $this", (closed ?: tornDown) < tornDown)
            assertEquals("View models not cleared with the teardown: $this", tornDown, cleared)
        }
    }

    private fun focusedNodes(): List<Int> = composeRule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.id }

    /** Switches to the keyboard's input mode, in which rows take the focus (touch gives it to none). */
    private fun useKeyboard() {
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
    }

    /** Always inside the override, so a new window size keeps the composition's structure, and its saved state. */
    @Composable
    private fun App() {
        inputModes = LocalInputModeManager.current
        val size = windowSize ?: LocalWindowInfo.current.containerDpSize
        DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(size)) {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(
                    uiState = MainActivityUiState.SignedIn,
                    navController = rememberNavController().also { navController = it },
                )
            }
        }
    }

    /** The Chats tab is the only destination: nothing was pushed. */
    private fun assertOnlyChatsTab() {
        val destinations =
            navController.currentBackStack.value
                .map { it.destination }
                .filterNot { it is NavGraph }
        assertEquals(1, destinations.size)
        assertTrue(destinations.single().hasRoute<ChatsRoute>())
        assertNotEquals(true, navController.currentDestination?.hasRoute<ChatRoute>())
    }

    /** Where the row of chat [title] is in the list scrolling it: there still as the list's layer moves. */
    private fun placeInList(title: String): Offset {
        val node = row(title).fetchSemanticsNode()
        val list = generateSequence(node.parent, SemanticsNode::parent).first { SemanticsActions.ScrollBy in it.config }
        return node.positionInRoot - list.positionInRoot
    }

    /**
     * Waits until the list composes nothing for longer than the header's count pace: its data still loading off the
     * main thread (the Unanswered and Drafts buttons) would otherwise come while a conversation covers it, and catch up
     * at Back, as it should, but in the frames counted.
     */
    private fun awaitSettled() {
        var quiet = 0
        val deadline = System.nanoTime() + TIMEOUT_MILLIS * NANOS_PER_MILLI
        while (quiet < QUIET_ROUNDS) {
            check(System.nanoTime() < deadline) { "never settled: ${counter.recomposedOwn}" }
            counter.reset()
            Thread.sleep(QUIET_ROUND_MILLIS)
            composeRule.waitForIdle()
            quiet = if (counter.recomposedOwn.isEmpty()) quiet + 1 else 0
        }
    }

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun assertNoNavigation() {
        composeRule.onAllNodes(isSelectable() and hasText(string(R.string.nav_chats))).assertCountEquals(0)
    }

    private fun assertNoRows() {
        composeRule.onAllNodes(hasContentDescription(GRACE_TITLE, substring = true)).assertCountEquals(0)
    }

    private fun assertNoMessage(chatId: Long) {
        composeRule
            .onAllNodes(hasContentDescription(ChatsScript.olderMessage.getValue(chatId), substring = true))
            .assertCountEquals(0)
    }

    /** A chat's row, named by its description, which starts with the title; the conversation's title is text. */
    private fun row(title: String): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(title, substring = true) and hasClickAction())

    /** An older message of [chatId]'s conversation, which its row never shows. */
    private fun message(chatId: Long): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(ChatsScript.olderMessage.getValue(chatId), substring = true))

    private fun awaitRow(title: String) = awaitNode(hasContentDescription(title, substring = true) and hasClickAction())

    private fun awaitNoRow(title: String) =
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule
                .onAllNodes(hasContentDescription(title, substring = true) and hasClickAction())
                .fetchSemanticsNodes()
                .isEmpty()
        }

    private fun awaitMessage(chatId: Long) =
        awaitNode(hasContentDescription(ChatsScript.olderMessage.getValue(chatId), substring = true))

    private fun awaitText(
        @StringRes id: Int,
    ) = awaitNode(hasText(string(id)))

    /** Waits for [matcher]: the screens get their state from a background dispatcher. */
    private fun awaitNode(matcher: SemanticsMatcher) {
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(matcher).assertIsDisplayed()
    }

    private fun tab(
        @StringRes label: Int,
    ): SemanticsNodeInteraction =
        composeRule.onNode((hasText(string(label)) or hasContentDescription(string(label))) and isSelectable())

    private fun text(
        @StringRes id: Int,
    ): SemanticsNodeInteraction = composeRule.onNode(hasText(string(id)))

    private fun string(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
        const val NANOS_PER_MILLI = 1_000_000L
        val COMPACT_SIZE = DpSize(411.dp, 891.dp)

        /** How far a back gesture comes before it is cancelled. */
        const val BACK_PROGRESS = 0.5f

        /** Frames of the test clock (16 ms each) after Back: the springs settle well within them. */
        const val BACK_FRAMES = 60

        /** Frames a finger stays on a row: shorter than a long press. */
        const val HELD_FRAMES = 5

        /**
         * A sync section that only clearing the conversation's view model writes (its player's release), so it shows
         * that the view model was cleared, not only that its store's composition went.
         */
        const val VIEW_MODEL_CLEARED = "chat.playback.release"

        /** A second tap soon after the first, before the conversation's messages are read. */
        const val SECOND_TAP_MILLIS = 100L

        /** Rounds of real time in a row in which nothing composes, for [awaitSettled]. */
        const val QUIET_ROUNDS = 4
        const val NEW_MESSAGE = 900L
        const val NEW_TEXT = "Cobol compiles"
        const val QUIET_ROUND_MILLIS = 100L

        /** The Chats tab's composables: its layout and its list. */
        val TAB = listOf("dev.kyralabs.pingogram.ui.ChatsListDetailKt", "dev.kyralabs.pingogram.feature.chats.")

        /** The layer pair the conversation leaves. */
        const val LAYER_PAIR = "ChatOverListKt.ChatOverListLayout"
    }
}

/** Says it is selected; unlike `isSelected()`, matches nodes without the property too, as not selected. */
private fun isMarkedSelected() =
    SemanticsMatcher("is marked selected") { it.config.getOrNull(SemanticsProperties.Selected) == true }

/** A checked check box, as rows in selection mode are. */
private fun isChecked() =
    SemanticsMatcher("is checked") { it.config.getOrNull(SemanticsProperties.ToggleableState) == ToggleableState.On }

private const val EXPANDED = "w840dp-h891dp-xxhdpi"
private const val MEDIUM = "w700dp-h891dp-xxhdpi"
private const val COMPACT = "w411dp-h891dp-xxhdpi"
