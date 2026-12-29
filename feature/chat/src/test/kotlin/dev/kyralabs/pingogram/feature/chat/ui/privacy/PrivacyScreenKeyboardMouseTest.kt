package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.RowSelection
import dev.kyralabs.pingogram.feature.chat.ui.SelectionEvent
import dev.kyralabs.pingogram.feature.chat.ui.drop.DragOutFile
import dev.kyralabs.pingogram.feature.chat.ui.drop.DragOutKind
import dev.kyralabs.pingogram.feature.chat.ui.drop.MessageDragOut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyActionsFixtures as Fixtures
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Kinds

/**
 * The keyboard and the mouse on a message the privacy screen hides (`REQUIREMENTS.md` FR-X25): a key that clicks what
 * has the focus in it only shows it, as a tap does, and nothing of it is dragged out; a right click opens its menu.
 * While messages are being selected, such a key selects the message, hidden or not, as a tap does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenKeyboardMouseTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nodes by lazy { PrivacyRowNodes(composeRule) }
    private val events = mutableListOf<ChatEvent>()
    private lateinit var inputModes: InputModeManager
    private var drags = 0

    private val dragOut =
        MessageDragOut(
            files = { listOf(DragOutFile("/files/photos/1.jpg", "image/jpeg", DragOutKind.Photo)) },
            drag = {
                drags++
                true
            },
            onStarted = {},
        )

    @Test
    fun `Enter on a hidden location shows it, and opens it once shown`() =
        assertSecondKeyActs(Kinds.location(), ChatEvent.OpenLocation(Fixtures.ID), Key.Enter) {
            clickable(R.string.content_open)
        }

    @Test
    fun `Space on a hidden file shows it, and opens it once shown`() =
        assertSecondKeyActs(
            Kinds.document(),
            ChatEvent.OpenFile(Fixtures.ID, Kinds.DOCUMENT_FILE),
            Key.Spacebar,
            Kinds.downloaded(),
        ) { clickable(R.string.content_open) }

    @Test
    fun `the centre key on a hidden message's quote shows it, and opens the quoted one once shown`() =
        assertSecondKeyActs(
            Fixtures.withEverything(Kinds.contact()),
            ChatEvent.OpenReply(Fixtures.REPLIED),
            Key.DirectionCenter,
        ) { clickable(R.string.chat_reply_open) }

    @Test
    fun `Enter held down on a hidden location only shows it`() {
        show(Kinds.location())
        focus(clickable(R.string.content_open))

        composeRule.onRoot().performKeyInput {
            keyDown(Key.Enter)
            advanceEventTime(HOLD_MILLIS)
            keyUp(Key.Enter)
        }
        composeRule.waitForIdle()

        assertEquals("hidden", false, nodes.isHidden())
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `Enter plays a hidden voice message, which stays hidden`() {
        show(Kinds.voice())
        // The button around the icon that names it.
        focus(nodes.described(nodes.string(R.string.content_play)).onParent())

        press(Key.Enter)

        assertEquals(listOf<ChatEvent>(ChatEvent.PlayPause(Fixtures.ID, Kinds.VOICE_FILE)), events)
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `a hidden photo cannot be dragged out, and can once shown`() {
        show(Fixtures.photo())

        dragRow()

        assertEquals("drags while hidden", 0, drags)
        assertTrue("still hidden", nodes.isHidden())
        nodes.show(nodes.string(R.string.chat_privacy_show))
        dragRow()
        assertEquals("drags once shown", 1, drags)
    }

    @Test
    fun `a right click on a hidden photo opens its menu and nothing of it`() {
        show(Fixtures.photo())

        nodes.row().performMouseInput { rightClick() }
        composeRule.waitForIdle()

        assertEquals(listOf<ChatEvent>(ChatEvent.ShowMessageActions(Fixtures.ID)), events)
        assertTrue("still hidden", nodes.isHidden())
    }

    @Test
    fun `in selection mode, Enter and Space on a visible message's photo only select the message`() {
        show(Fixtures.photo(), selection = RowSelection(isSelected = false), privacyScreen = false)

        assertKeysOnPhotoToggle()
    }

    @Test
    fun `in selection mode, Enter and Space on a hidden message's photo only select it, and it stays hidden`() {
        show(Fixtures.photo(), selection = RowSelection(isSelected = false))

        assertKeysOnPhotoToggle()

        assertTrue("still hidden", nodes.isHidden())
    }

    /** Every key that clicks, pressed on the photo inside the row, sends that the message is toggled, and no more. */
    private fun assertKeysOnPhotoToggle() {
        focus(clickable(R.string.content_open))
        for (key in listOf(Key.Enter, Key.Spacebar, Key.NumPadEnter, Key.DirectionCenter)) {
            events.clear()
            press(key)
            assertEquals("sent by $key", listOf<ChatEvent>(SelectionEvent.Toggle(Fixtures.ID)), events)
        }
    }

    private fun show(
        bubble: ChatItem.Bubble,
        fileState: FileState? = null,
        selection: RowSelection? = null,
        privacyScreen: Boolean = true,
    ) {
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides privacyScreen) {
                    PrivacyKindsRows(
                        listOf(bubble),
                        { events += it },
                        fileState = fileState,
                        dragOut = dragOut,
                        selection = selection,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals("hidden at first", privacyScreen, nodes.isHidden())
    }

    /** What a click named [label] acts on inside the row; screen readers reach it as an action of the row instead. */
    private fun clickable(label: Int): SemanticsNodeInteraction {
        val name = nodes.string(label)
        val matcher = SemanticsMatcher("click '$name'") { it.config.getOrNull(SemanticsActions.OnClick)?.label == name }
        return composeRule.onNode(matcher, useUnmergedTree = true)
    }

    /** Gives [node] the keyboard's focus, as Tab would. */
    private fun focus(node: SemanticsNodeInteraction) {
        composeRule.runOnIdle { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        node.requestFocus()
        composeRule.waitForIdle()
        node.assertIsFocused()
    }

    private fun press(key: Key) {
        composeRule.onRoot().performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    /** A long press on the row, then a move, as a finger drags its photo into another app. */
    private fun dragRow() {
        nodes.row().performTouchInput {
            down(center)
            advanceEventTime(HOLD_MILLIS)
            moveBy(Offset(0f, height / 4f))
            up()
        }
        composeRule.waitForIdle()
    }

    private fun assertSecondKeyActs(
        bubble: ChatItem.Bubble,
        expected: ChatEvent,
        key: Key,
        fileState: FileState? = null,
        node: () -> SemanticsNodeInteraction,
    ) {
        show(bubble, fileState)
        focus(node())

        press(key)

        assertEquals("sent by the first press", emptyList<ChatEvent>(), events)
        assertEquals("hidden after the first press", false, nodes.isHidden())
        focus(node())
        press(key)
        assertEquals("sent by the second press", listOf(expected), events)
    }

    private companion object {
        const val HOLD_MILLIS = 1_000L
    }
}
