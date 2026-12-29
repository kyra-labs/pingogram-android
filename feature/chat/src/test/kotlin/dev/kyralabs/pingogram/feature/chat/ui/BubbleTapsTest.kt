package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.DoubleTapAction
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.text.UiText
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A bubble's taps ([bubbleTaps]) in its row: a tap opens the message's actions, once no second one can make it a double
 * tap; the bubble shows the press until then ([BubblePress]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class BubbleTapsTest {
    /** The system's animator duration scale, as Compose applies it to every animation; 0 turns them off. */
    private val durationScale =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private val events = mutableListOf<ChatEvent>()

    /** What asked for the actions ahead, or dropped them: nothing the user sees. */
    private val ahead = mutableListOf<ChatEvent>()
    private val haptics = mutableListOf<HapticFeedbackType>()
    private val lift = MessageLiftState()
    private val opener =
        ActionsOpener(
            messageId = MESSAGE,
            onEvent = { if (it in listOf(prepared, forgotten)) ahead += it else events += it },
            haptics =
                object : HapticFeedback {
                    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                        haptics += hapticFeedbackType
                    }
                },
            lift = lift,
            press = BubblePress(tween(FADE_MILLIS)),
        )
    private var doubleTaps = 0
    private var inside = 0

    private val opened = listOf<ChatEvent>(ChatEvent.ShowMessageActions(MESSAGE))
    private val prepared get() = ChatEvent.PrepareMessageActions(MESSAGE)
    private val forgotten get() = ChatEvent.ForgetMessageActions(MESSAGE)
    private var showsBubble by mutableStateOf(true)

    /** A bubble with something of its own to tap in its corner, below the top of its row, and the page's rest below. */
    private fun setBubble(doubleTap: Boolean) {
        val onDoubleTap: (() -> Unit)? = if (doubleTap) ({ doubleTaps++ }) else null
        composeRule.setContent {
            Column(Modifier.countTouches(lift.touches)) {
                if (showsBubble) {
                    Box(Modifier.onLongPress(opener, opener.onSecondaryClick).padding(top = ABOVE)) {
                        Box(Modifier.size(BUBBLE_SIZE).testTag(BUBBLE).bubbleTaps(opener, onDoubleTap)) {
                            Box(Modifier.size(INSIDE_SIZE).testTag(INSIDE).clickable { inside++ })
                        }
                    }
                }
                Box(Modifier.size(BUBBLE_SIZE).testTag(ELSEWHERE))
            }
        }
        composeRule.mainClock.autoAdvance = false
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) =
        composeRule.onNodeWithTag(BUBBLE).performTouchInput(block)

    private fun letPass(millis: Long = DOUBLE_TAP_MILLIS) = composeRule.mainClock.advanceTimeBy(millis)

    @Test
    fun `a tap opens the actions from the message's row once no second tap can follow`() {
        setBubble(doubleTap = true)

        touch { click() }
        letPass(DOUBLE_TAP_MILLIS / 2)
        assertEquals(emptyList<ChatEvent>(), events)
        letPass()

        assertEquals(opened, events)
        val row = checkNotNull(lift.anchor)
        val bubble = composeRule.onNodeWithTag(BUBBLE).fetchSemanticsNode().boundsInWindow
        assertEquals(bubble.bottom, row.bounds.bottom, 0f)
        assertTrue(row.bounds.top < bubble.top)
        assertEquals(bubble.center.y, checkNotNull(row.pressedAt), 1f)
        // The haptic belongs to a long press.
        assertEquals(emptyList<HapticFeedbackType>(), haptics)
    }

    @Test
    fun `a tap in the message's row above the bubble opens nothing`() {
        setBubble(doubleTap = false)

        touch { click(Offset(centerX, -ABOVE.toPx() / 2)) }
        letPass()

        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `where a double tap does nothing, a tap opens the actions at once`() {
        setBubble(doubleTap = false)

        touch { click() }
        composeRule.mainClock.advanceTimeByFrame()

        assertEquals(opened, events)
        assertEquals(emptyList<ChatEvent>(), ahead)
    }

    @Test
    fun `what the actions show is asked for as the finger lifts, before the wait for a second tap`() {
        setBubble(doubleTap = true)

        touch { down(center) }
        letPass(DOUBLE_TAP_MILLIS / 2)
        assertEquals(emptyList<ChatEvent>(), ahead)
        touch { up() }
        assertEquals(listOf<ChatEvent>(prepared), ahead)
        assertEquals(emptyList<ChatEvent>(), events)
        letPass(SETTLE_MILLIS)

        assertEquals(listOf<ChatEvent>(prepared), ahead)
        assertEquals(opened, events)
    }

    @Test
    fun `a second tap, a scroll and a press elsewhere drop what was asked for`() {
        setBubble(doubleTap = true)
        val dropped = listOf(prepared, forgotten)

        touch { doubleClick() }
        assertEquals(dropped, ahead)
        letPass(SETTLE_MILLIS)

        touch {
            click()
            advanceEventTime(DOUBLE_TAP_MILLIS / 2)
            swipeRight()
        }
        assertEquals(dropped + dropped, ahead)
        letPass(SETTLE_MILLIS)

        touch { click() }
        composeRule.onNodeWithTag(ELSEWHERE).performTouchInput { down(center) }
        letPass(SETTLE_MILLIS)
        assertEquals(dropped + dropped + dropped, ahead)
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `a bubble that leaves the page during the wait drops what was asked for`() {
        setBubble(doubleTap = true)

        touch { click() }
        showsBubble = false
        letPass(SETTLE_MILLIS)

        assertEquals(listOf(prepared, forgotten), ahead)
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `a double tap does its own thing once and opens nothing`() {
        setBubble(doubleTap = true)

        touch { doubleClick() }
        letPass(SETTLE_MILLIS)

        assertEquals(1, doubleTaps)
        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `two slow taps are two taps`() {
        setBubble(doubleTap = true)

        repeat(2) {
            touch { click() }
            letPass(SETTLE_MILLIS)
        }

        assertEquals(opened + opened, events)
        assertEquals(0, doubleTaps)
    }

    @Test
    fun `a press elsewhere on the page ends the tap's wait`() {
        setBubble(doubleTap = true)

        touch { click() }
        letPass(DOUBLE_TAP_MILLIS / 2)
        composeRule.onNodeWithTag(ELSEWHERE).performTouchInput { down(center) }
        letPass(SETTLE_MILLIS)

        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `a mouse wheel's turn elsewhere on the page ends the tap's wait`() {
        setBubble(doubleTap = true)

        touch { click() }
        letPass(DOUBLE_TAP_MILLIS / 2)
        composeRule.onNodeWithTag(ELSEWHERE).performMouseInput { scroll(1f) }
        letPass(SETTLE_MILLIS)

        assertEquals(emptyList<ChatEvent>(), events)
    }

    @Test
    fun `a tap on something of its own inside opens nothing, nor does it as the second of two`() {
        setBubble(doubleTap = true)

        composeRule.onNodeWithTag(INSIDE).performTouchInput { click() }
        letPass(SETTLE_MILLIS)
        touch { click() }
        composeRule.onNodeWithTag(INSIDE).performTouchInput { click() }
        letPass(SETTLE_MILLIS)

        assertEquals(2, inside)
        assertEquals(emptyList<ChatEvent>(), events)
        assertEquals(0, doubleTaps)
    }

    @Test
    fun `a long press opens the actions once, with its haptic, and is no tap`() {
        setBubble(doubleTap = true)

        touch { longClick() }
        letPass(SETTLE_MILLIS)

        assertEquals(opened, events)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
        assertEquals(0, doubleTaps)
    }

    @Test
    fun `a finger that moves across the bubble does not tap it, nor does one that moves after a tap`() {
        setBubble(doubleTap = true)

        touch { swipeRight() }
        letPass(SETTLE_MILLIS)
        touch {
            click()
            advanceEventTime(DOUBLE_TAP_MILLIS / 2)
            swipeRight()
        }
        letPass(SETTLE_MILLIS)

        assertEquals(emptyList<ChatEvent>(), events)
        assertEquals(0, doubleTaps)
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun `a mouse's click opens nothing, and a right click opens the actions`() {
        setBubble(doubleTap = false)

        composeRule.onNodeWithTag(BUBBLE).performMouseInput { click() }
        letPass(SETTLE_MILLIS)
        assertEquals(emptyList<ChatEvent>(), events)
        assertEquals(0f, opener.press.strength, 0f)

        composeRule.onNodeWithTag(BUBBLE).performMouseInput { rightClick() }
        letPass(SETTLE_MILLIS)
        assertEquals(opened, events)
        assertTrue(lift.takesFocus)
    }

    @Test
    fun `the bubble shows a finger that stays, and nothing of one that scrolls on at once`() {
        setBubble(doubleTap = true)

        touch { down(center) }
        composeRule.mainClock.advanceTimeByFrame()
        touch { moveBy(Offset(0f, 2 * viewConfiguration.touchSlop)) }
        letPass()
        assertEquals(0f, opener.press.strength, 0f)
        touch { up() }

        touch { down(center) }
        letPass()
        assertEquals(1f, opener.press.strength, 0f)
        touch { cancel() }
        letPass()
        assertEquals(0f, opener.press.strength, 0f)
    }

    @Test
    fun `a quick tap shows whole while it waits for a second one, and has faded as the actions open`() {
        setBubble(doubleTap = true)

        touch { click() }
        var strongest = 0f
        while (events.isEmpty()) {
            strongest = maxOf(strongest, opener.press.strength)
            composeRule.mainClock.advanceTimeByFrame()
        }

        assertEquals(1f, strongest, 0f)
        assertEquals(0f, opener.press.strength, 0f)
        // The copy the menu lifts goes on with the same press.
        assertSame(opener.press, lift.anchor?.press)
    }

    @Test
    fun `with animations off, a tap shows until the actions open`() {
        durationScale.scaleFactor = 0f
        setBubble(doubleTap = true)

        touch { click() }
        // The frame that shows it.
        repeat(2) { composeRule.mainClock.advanceTimeByFrame() }
        while (events.isEmpty()) {
            assertEquals(1f, opener.press.strength, 0f)
            composeRule.mainClock.advanceTimeByFrame()
        }
        letPass()

        assertEquals(0f, opener.press.strength, 0f)
    }

    @Test
    fun `with animations off, a tap that opens the actions at once fades at once`() {
        durationScale.scaleFactor = 0f
        setBubble(doubleTap = false)

        touch { click() }
        letPass(DOUBLE_TAP_MILLIS / 2)

        assertEquals(opened, events)
        assertEquals(0f, opener.press.strength, 0f)
    }

    @Test
    fun `the quick reaction goes to the message on the sides set to react`() {
        var incoming: (() -> Unit)? = null
        var outgoing: (() -> Unit)? = null
        var failed: (() -> Unit)? = null
        composeRule.setContent {
            val toggles = rememberReactionToggleState()
            CompositionLocalProvider(
                LocalDoubleTapReaction provides
                    DoubleTapReaction(HEART, incoming = DoubleTapAction.React, outgoing = DoubleTapAction.Nothing),
            ) {
                incoming = rememberDoubleTapReaction(bubble(isOutgoing = false), toggles) { events += it }
                outgoing = rememberDoubleTapReaction(bubble(isOutgoing = true), toggles) { events += it }
                failed =
                    rememberDoubleTapReaction(
                        bubble(isOutgoing = false).copy(status = OutgoingStatus.Failed),
                        toggles,
                    ) { events += it }
            }
        }

        composeRule.runOnIdle { incoming!!.invoke() }

        assertEquals(listOf(ChatEvent.ToggleReaction(MESSAGE, HEART)), events)
        assertNull(outgoing)
        assertNull(failed)
    }

    @Test
    fun `a side set to reply replies to the message, without the quick reaction`() {
        var incoming: (() -> Unit)? = null
        var outgoing: (() -> Unit)? = null
        composeRule.setContent {
            val toggles = rememberReactionToggleState()
            CompositionLocalProvider(
                LocalDoubleTapReaction provides
                    DoubleTapReaction(reaction = null, DoubleTapAction.Reply, DoubleTapAction.Nothing),
            ) {
                incoming = rememberDoubleTapReaction(bubble(isOutgoing = false), toggles) { events += it }
                outgoing = rememberDoubleTapReaction(bubble(isOutgoing = true), toggles) { events += it }
            }
        }

        composeRule.runOnIdle { incoming!!.invoke() }

        assertEquals(listOf<ChatEvent>(ChatEvent.Reply(MESSAGE)), events)
        assertNull(outgoing)
    }

    @Test
    fun `nothing reacts while no conversation provides the quick reaction`() {
        var onDoubleTap: (() -> Unit)? = {}
        composeRule.setContent {
            onDoubleTap = rememberDoubleTapReaction(bubble(isOutgoing = false), rememberReactionToggleState()) {}
        }
        composeRule.waitForIdle()

        assertNull(onDoubleTap)
    }

    private fun bubble(isOutgoing: Boolean): ChatItem.Bubble {
        val formatted = FormattedText("Hi", persistentListOf())
        return ChatItem.Bubble(
            id = MESSAGE,
            isOutgoing = isOutgoing,
            position = GroupPosition.Single,
            sender = UiText.Plain("Ada"),
            senderId = 2,
            showsSenderName = false,
            avatar = null,
            hasAvatarColumn = false,
            time = "9:41 AM",
            isEdited = false,
            status = if (isOutgoing) OutgoingStatus.Sent else null,
            forwardedFrom = null,
            reply = null,
            content = MessageContent.Text(formatted, linkPreview = null),
            contentLabel = null,
            text = formatted,
            spoilersRevealed = false,
            linkPreview = null,
            reactions = persistentListOf(),
            date = UiText.Plain("Today"),
        )
    }

    private companion object {
        const val BUBBLE = "bubble"
        const val INSIDE = "inside"
        const val ELSEWHERE = "elsewhere"
        const val MESSAGE = 7L
        val BUBBLE_SIZE = 120.dp
        val INSIDE_SIZE = 40.dp
        val ABOVE = 20.dp
        val HEART = ReactionLabel.Emoji("❤")

        /** Android's timeout for a second tap, and longer than it. */
        const val DOUBLE_TAP_MILLIS = 300L
        const val SETTLE_MILLIS = 1_000L
        const val FADE_MILLIS = 100
    }
}
