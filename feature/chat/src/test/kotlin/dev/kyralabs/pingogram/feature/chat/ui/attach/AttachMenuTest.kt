package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeDown
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.MESSAGE_LIST_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.MessageSelection
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The attach menu inside the composer's bar (`docs/DESIGN_SYSTEM.md` §6 "Attach menu"): what opens and closes it, what
 * a touch on the messages does while it is open, and what a screen reader and a keyboard get.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AttachMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val menu by lazy { AttachMenuRobot(composeRule) }

    @Test
    fun `the menu opens inside the bar, above the field, with all its options`() {
        menu.setScreen()
        val closed = menu.bar.boundsInRoot

        menu.open()

        val bar = menu.bar.boundsInRoot
        val field = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertEquals(closed.bottom, bar.bottom)
        assertTrue("$closed grows to $bar", bar.top < closed.top)
        listOf("Gallery", "Camera", "File", "Location", "Contact", "Poll", "Checklist").forEach { name ->
            val option = menu.option(name).fetchSemanticsNode().boundsInRoot
            assertTrue("$name at $option in $bar", option.top > bar.top && option.bottom < field.top)
        }
    }

    @Test
    fun `attach says whether the menu is expanded, and closes it again`() {
        menu.setScreen()
        menu.attach.assert(has(SemanticsActions.Expand)).assert(!has(SemanticsActions.Collapse))

        menu.attach.performSemanticsAction(SemanticsActions.Expand)
        composeRule.waitForIdle()
        assertTrue(menu.hasOptions)
        menu.attach.assert(has(SemanticsActions.Collapse)).assert(!has(SemanticsActions.Expand))

        menu.attach.performClick()
        composeRule.waitForIdle()
        assertFalse(menu.hasOptions)
        menu.attach.assert(has(SemanticsActions.Expand))
    }

    @Test
    fun `an option is picked once, however fast it is tapped`() {
        menu.setScreen()
        menu.open()
        composeRule.mainClock.autoAdvance = false

        repeat(2) { menu.option("Gallery").performTouchInput { click() } }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertEquals(listOf(AttachOption.Gallery), menu.picked)
        assertFalse(menu.hasOptions)
    }

    @Test
    fun `back closes the menu, following the gesture, and a cancelled gesture leaves it open`() {
        menu.setScreen()
        menu.open()
        val open = menu.bar.boundsInRoot.height

        menu.swipeBack(progress = 0.5f)
        assertTrue("it follows", menu.bar.boundsInRoot.height < open)
        menu.back { dispatchOnBackCancelled() }
        assertEquals(open, menu.bar.boundsInRoot.height)
        assertTrue(menu.hasOptions)

        menu.back { onBackPressed() }
        assertFalse(menu.hasOptions)
    }

    @Test
    fun `a swipe down closes the menu, a short one does not`() {
        menu.setScreen()
        menu.open()
        val open = menu.bar.boundsInRoot.height

        menu.option("Gallery").performTouchInput { swipeDown(centerY, centerY + SHORT_SWIPE, SLOW_MILLIS) }
        composeRule.waitForIdle()
        assertEquals(open, menu.bar.boundsInRoot.height)
        assertTrue("nothing picked", menu.picked.isEmpty())

        menu.option("Gallery").performTouchInput { swipeDown(centerY, centerY + LONG_SWIPE, SLOW_MILLIS) }
        composeRule.waitForIdle()
        assertFalse(menu.hasOptions)
        assertTrue("nothing picked", menu.picked.isEmpty())
    }

    @Test
    fun `a tap on the messages closes the menu and nothing else`() {
        menu.setScreen()
        menu.open()
        menu.events.clear()

        messages().performTouchInput { click(center) }
        composeRule.waitForIdle()

        assertFalse(menu.hasOptions)
        assertEquals(emptyList<ChatEvent>(), menu.events.filterNot { it is ChatEvent.MessagesVisible })
    }

    @Test
    @Config(qualifiers = SHORT_WINDOW)
    fun `a scroll of the messages closes the menu and scrolls`() {
        menu.setScreen()
        menu.open()

        messages().performTouchInput { swipeDown(centerY, bottom) }
        composeRule.waitForIdle()

        assertFalse(menu.hasOptions)
        val scrolled = messages().fetchSemanticsNode().config[SEMANTICS_SCROLL].value()
        assertTrue("scrolled by $scrolled", scrolled > 0f)
    }

    @Test
    fun `a touch the system takes for a back gesture leaves the menu to that gesture`() {
        menu.setScreen()
        menu.open()

        messages().performTouchInput {
            down(centerLeft)
            moveBy(Offset(viewConfiguration.touchSlop * 2, 0f))
            cancel()
        }
        composeRule.waitForIdle()

        assertTrue(menu.hasOptions)
    }

    @Test
    fun `Esc closes the menu`() {
        menu.setScreen()
        menu.open()

        composeRule.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Escape) }
        composeRule.waitForIdle()

        assertFalse(menu.hasOptions)
    }

    @Test
    fun `selection mode closes the menu, which stays closed after it`() {
        val selection = MessageSelection(persistentSetOf(11L), persistentListOf())
        assertClosedBy(
            start = { menu.state = menu.state.copy(selection = selection) },
            end = { menu.state = AttachMenuRobot.everyOption },
        )
    }

    @Test
    fun `the search closes the menu, which stays closed after it`() =
        assertClosedBy(start = { menu.search = ChatSearchUiState() }, end = { menu.search = null })

    @Test
    fun `an edit closes the menu, which stays closed after it`() =
        assertClosedBy(
            start = { menu.state = menu.state.copy(composer = ChatPreviewData.editing.composer) },
            end = { menu.state = AttachMenuRobot.everyOption },
        )

    @Test
    fun `with a screen reader the first option gets the focus, and attach gets it back`() {
        val accessibility =
            RuntimeEnvironment.getApplication().getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        shadowOf(accessibility).setEnabled(true)
        shadowOf(accessibility).setTouchExplorationEnabled(true)
        menu.setScreen()

        menu.open()
        menu.option("Gallery").assertIsFocused()

        menu.back { onBackPressed() }
        menu.attach.assertIsFocused()
    }

    @Test
    fun `a touch leaves the focus in the field`() {
        menu.setScreen()
        val field = composeRule.onNode(hasSetTextAction())
        field.performClick()

        menu.open()
        field.assertIsFocused()

        menu.back { onBackPressed() }
        field.assertIsFocused()
    }

    private fun assertClosedBy(
        start: () -> Unit,
        end: () -> Unit,
    ) {
        menu.setScreen()
        menu.open()
        assertTrue(menu.hasOptions)

        composeRule.runOnUiThread(start)
        composeRule.waitForIdle()
        composeRule.runOnUiThread(end)
        composeRule.waitForIdle()

        assertFalse(menu.hasOptions)
    }

    private fun messages() = composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG)

    private fun has(action: SemanticsPropertyKey<*>) = SemanticsMatcher.keyIsDefined(action)

    private companion object {
        /** Shorter than the messages, so they scroll. */
        const val SHORT_WINDOW = "w411dp-h640dp-xxhdpi"
        const val SHORT_SWIPE = 90f
        const val LONG_SWIPE = 350f

        /** Slow enough that the finger's way counts, not its speed. */
        const val SLOW_MILLIS = 1_500L
        val SEMANTICS_SCROLL = SemanticsProperties.VerticalScrollAxisRange
    }
}
