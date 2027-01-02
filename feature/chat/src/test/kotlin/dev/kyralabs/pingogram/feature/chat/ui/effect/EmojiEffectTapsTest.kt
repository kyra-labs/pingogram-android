package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.activity.ComponentActivity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.ReactionLabel
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.CHAT
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.NEWEST
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.NONE
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.WITH_EFFECT
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.chatOf
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.emoji
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.text
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The user's own taps on a big emoji (`REQUIREMENTS.md` FR-X32): each plays an effect, or two react as anywhere. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class EmojiEffectTapsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val screen by lazy { EmojiEffectScreen(composeRule) }

    /** The haptic comes with an effect's first frame, so it counts the effects that started. */
    private val started get() = screen.haptics.count { it == HapticFeedbackType.Confirm }

    @Test
    fun `two quick taps on an emoji with an effect play two, and neither react nor reply`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.show()

        screen.tap(NEWEST, times = 2)
        screen.drawUntil { started == 2 }

        assertEquals(2, screen.playing)
        assertEquals(listOf(CHAT to NEWEST, CHAT to NEWEST), screen.effects.tapped)
        assertEquals(emptyList<ChatEvent>(), screen.doubleTaps)
        screen.drawUntil { screen.playing == 0 }
        // The user's own effects tell the other person nothing: TDLib did.
        assertEquals(emptyList<Any>(), screen.actions.sent)
    }

    @Test
    fun `two quick taps on an emoji without one react as on any message`() {
        screen.effects.answer = { NONE }
        screen.show()

        screen.tap(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)

        assertEquals(listOf<ChatEvent>(ChatEvent.ToggleReaction(NEWEST, ReactionLabel.Emoji("❤"))), screen.doubleTaps)
        assertEquals(0, screen.playing)
    }

    @Test
    fun `one tap on an emoji without an effect opens the message's actions`() {
        screen.effects.answer = { NONE }
        screen.show()

        screen.tap(NEWEST)
        screen.draw(SOME_FRAMES)

        assertEquals(listOf(CHAT to NEWEST), screen.effects.tapped)
        assertEquals(emptyList<ChatEvent>(), screen.doubleTaps)
        assertEquals(emptyList<HapticFeedbackType>(), screen.haptics)
        assertEquals(1, screen.menus)
    }

    @Test
    fun `beside an emoji with an effect one tap opens the message's actions and two react, without the effect`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.show()

        screen.tapBeside(NEWEST)
        screen.draw(SOME_FRAMES)
        assertEquals(1, screen.menus)
        screen.tapBeside(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)

        assertEquals(1, screen.menus)
        assertEquals(listOf<ChatEvent>(ChatEvent.ToggleReaction(NEWEST, ReactionLabel.Emoji("❤"))), screen.doubleTaps)
        assertEquals(emptyList<Any>(), screen.effects.tapped)
        assertEquals(0, screen.playing)
    }

    @Test
    fun `an answer soon after the double-tap timeout still opens the message's actions`() {
        val answer = CompletableDeferred<Unit>()
        screen.effects.answer = { answer.await().let { NONE } }
        screen.show()

        screen.tap(NEWEST)
        screen.draw(SOON_FRAMES)
        assertEquals(0, screen.menus)
        answer.complete(Unit)
        screen.draw(SOME_FRAMES)

        assertEquals(1, screen.menus)
    }

    @Test
    fun `a late answer opens nothing`() {
        val answer = CompletableDeferred<Unit>()
        screen.effects.answer = { answer.await().let { NONE } }
        screen.show()

        screen.tap(NEWEST)
        screen.draw(LATE_FRAMES)
        answer.complete(Unit)
        screen.draw(SOME_FRAMES)

        assertEquals(0, screen.menus)
    }

    @Test
    fun `a tapped emoji scrolled away before the answer opens nothing, nor the menu of the message in its place`() {
        val answer = CompletableDeferred<Unit>()
        screen.effects.answer = { answer.await().let { NONE } }
        screen.state = chatOf(emoji(NEWEST), *Array(MANY) { emoji(NEWEST - 1 - it) })
        screen.show()

        screen.tap(NEWEST)
        screen.draw(SOON_FRAMES)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(MANY)
        screen.draw(1)
        answer.complete(Unit)
        screen.draw(SOME_FRAMES)

        assertEquals(0, screen.menus)
    }

    @Test
    fun `a touch elsewhere before the answer leaves the actions closed`() {
        val answer = CompletableDeferred<Unit>()
        screen.effects.answer = { answer.await().let { NONE } }
        screen.state = chatOf(emoji(NEWEST), text(NEWEST + 1))
        screen.show()

        screen.tap(NEWEST)
        screen.draw(SOON_FRAMES)
        screen.row(NEWEST + 1).performTouchInput { down(center) }
        answer.complete(Unit)
        screen.draw(1)

        assertEquals(0, screen.menus)
    }

    @Test
    fun `without an effect, an emoji that rests plays once more`() {
        screen.effects.answer = { NONE }
        screen.show(loop = false)
        screen.draw(2 * EMOJI_FRAMES)
        val rested = screen.framesOf(NEWEST)

        screen.draw(SOME_FRAMES)
        assertEquals(rested, screen.framesOf(NEWEST))
        screen.tap(NEWEST)
        screen.draw(2 * EMOJI_FRAMES)

        assertTrue(screen.framesOf(NEWEST) >= rested + EMOJI_FRAMES / 2)
    }

    @Test
    fun `the tapped emoji plays on under its effect while another lends its place`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.state = chatOf(emoji(NEWEST + 1), emoji(NEWEST))
        screen.show(places = 2)

        // The second time, the tapped one has played longest, which would lend first.
        repeat(2) { turn ->
            screen.tap(NEWEST)
            screen.drawUntil { started == turn + 1 }
            val tapped = screen.framesOf(NEWEST)
            val other = screen.framesOf(NEWEST + 1)
            screen.draw(SOME_FRAMES)

            assertEquals(1, screen.playing)
            assertTrue(screen.framesOf(NEWEST) > tapped + 1)
            assertEquals(other, screen.framesOf(NEWEST + 1))
            screen.drawUntil { screen.playing == 0 }
            screen.draw(SOME_FRAMES)
            assertTrue(screen.framesOf(NEWEST + 1) > other + 1)
        }
    }

    @Test
    fun `a second tap waits for the answer to the first before it reacts`() {
        val first = CompletableDeferred<Unit>()
        screen.effects.answer = {
            if (screen.effects.tapped.size == 1) first.await()
            NONE
        }
        screen.show()

        screen.tap(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)
        // The second tap was sent at once all the same.
        assertEquals(2, screen.effects.tapped.size)
        assertEquals(emptyList<ChatEvent>(), screen.doubleTaps)

        first.complete(Unit)
        screen.draw(SOME_FRAMES)
        assertEquals(1, screen.doubleTaps.size)
    }

    @Test
    fun `a 404 after an effect leaves reactions alone, until the emoji is edited`() {
        var answers = 0
        screen.effects.answer = { if (answers++ == 0) WITH_EFFECT else NONE }
        screen.show()
        screen.tap(NEWEST)
        screen.drawUntil { started == 1 }
        screen.drawUntil { screen.playing == 0 }

        screen.tap(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)
        assertEquals(3, answers)
        assertEquals(emptyList<ChatEvent>(), screen.doubleTaps)

        screen.state = chatOf(emoji(NEWEST, "👍"))
        screen.draw(SOME_FRAMES)
        screen.tap(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)
        assertEquals(1, screen.doubleTaps.size)
    }

    @Test
    fun `a fourth tap while three wait or play is not sent and does nothing`() {
        val answers = List(3) { CompletableDeferred<Unit>() }
        screen.effects.answer = {
            answers[screen.effects.tapped.size - 1].await()
            WITH_EFFECT
        }
        screen.show()

        // All three still wait for their answer.
        screen.tap(NEWEST, times = 5)
        screen.draw(1)
        assertEquals(3, screen.effects.tapped.size)

        // Now they play or load.
        answers.forEach { it.complete(Unit) }
        screen.drawUntil { started == 3 }
        screen.tap(NEWEST, times = 2)
        screen.draw(1)

        assertEquals(3, screen.effects.tapped.size)
        assertEquals(3, screen.playing)
        assertEquals(emptyList<ChatEvent>(), screen.doubleTaps)
        assertEquals(List(3) { HapticFeedbackType.Confirm }, screen.haptics)
    }

    @Test
    fun `the user's heart starts with a heartbeat, which stops where the effect ends first`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.state = chatOf(emoji(NEWEST, emoji = "❤️"))
        screen.show()

        screen.tap(NEWEST)
        screen.drawUntil { screen.haptics.isNotEmpty() }
        assertEquals(listOf(AppHapticEffect.Heartbeat(0)), screen.haptics)
        // The effect here lasts half a second, so only the first two beats are in it.
        screen.drawUntil { screen.playing == 0 }
        screen.draw(SOME_FRAMES * 4)

        assertEquals(List(2) { AppHapticEffect.Heartbeat(it) }, screen.haptics)
    }

    @Test
    fun `a second heart's beat takes the place of the first's, and the other person's has none`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.state = chatOf(emoji(NEWEST, emoji = "❤"))
        screen.show()

        screen.tapByOther(NEWEST)
        screen.drawUntil { screen.playing == 1 }
        screen.drawUntil { screen.playing == 0 }
        assertEquals(emptyList<Any>(), screen.haptics)

        screen.tap(NEWEST, times = 2)
        screen.drawUntil { screen.playing == 2 }
        screen.drawUntil { screen.playing == 0 }

        assertEquals(1, screen.haptics.count { it == AppHapticEffect.Heartbeat(1) })
    }

    @Test
    fun `while power saving holds stickers still no tap is sent, and a double tap reacts`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.still.value = true
        screen.show()

        screen.tap(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)

        assertEquals(emptyList<Pair<Long, Long>>(), screen.effects.tapped)
        assertEquals(1, screen.doubleTaps.size)
        assertEquals(0, screen.playing)
    }

    @Test
    fun `a secret chat's emoji has no effects`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.show(ChatType.Secret(secretChatId = 1, userId = CHAT))

        screen.tap(NEWEST, times = 2)
        screen.draw(SOME_FRAMES)

        assertEquals(emptyList<Pair<Long, Long>>(), screen.effects.tapped)
        assertEquals(1, screen.doubleTaps.size)
        assertEquals(string(R.string.message_actions_open), clickLabel())
    }

    @Test
    fun `taps on an emoji with an effect open no actions, not even once they come too fast for one`() {
        var answers = 0
        screen.effects.answer = { if (answers++ == 0) WITH_EFFECT else NONE }
        screen.show()

        repeat(2) {
            screen.tap(NEWEST)
            screen.draw(SOME_FRAMES)
        }

        assertEquals(2, answers)
        assertEquals(0, screen.menus)
    }

    @Test
    fun `screen readers play the effect with the message's click`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.show()

        assertEquals(string(R.string.message_action_play_effect), clickLabel())
        composeRule.assertAccessible()
        screen.row(NEWEST).performSemanticsAction(SemanticsActions.OnClick)
        screen.drawUntil { started == 1 }
    }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun clickLabel(): String? =
        screen
            .row(NEWEST)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.OnClick)
            ?.label

    private companion object {
        const val SOME_FRAMES = 20

        /** Past the double-tap timeout (300 ms), and past the time an answer still opens the actions after it. */
        const val SOON_FRAMES = 25
        const val LATE_FRAMES = 60

        /** More messages than the screen shows. */
        const val MANY = 40

        /** How long an emoji or effect plays: half a second. */
        const val EMOJI_FRAMES = 30
    }
}
