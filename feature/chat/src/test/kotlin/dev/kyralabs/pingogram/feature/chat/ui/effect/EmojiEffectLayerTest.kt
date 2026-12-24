package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatAction
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.MESSAGE_LIST_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.MessageSelection
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.CHAT
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.DOWNLOADED
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.EFFECT
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.NEWEST
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.WITH_EFFECT
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.chatOf
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.emoji
import dev.kyralabs.pingogram.feature.chat.ui.effect.EmojiEffectScreen.Companion.text
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The other person's effects (`REQUIREMENTS.md` FR-X32), where an effect is over the chat, and what ends one. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class EmojiEffectLayerTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val screen by lazy { EmojiEffectScreen(composeRule) }

    /** What the other person was told, "watching 🎉" once. */
    private val watching: List<Triple<Long, MessageTopic?, ChatAction?>> =
        listOf(Triple(CHAT, null, ChatAction.WatchingAnimations("🎉")))

    @Test
    fun `the other person's tap plays, and tells them only once it shows, without a haptic`() {
        screen.show()
        screen.setEffectFile(DOWNLOADING)

        screen.tapByOther(NEWEST)
        screen.draw(SOME_FRAMES)
        assertEquals(1, screen.playing)
        assertEquals(emptyList<Any>(), screen.actions.sent)

        screen.setEffectFile(DOWNLOADED)
        screen.drawUntil { screen.actions.sent.isNotEmpty() }
        screen.drawUntil { screen.playing == 0 }
        assertEquals(watching, screen.actions.sent)
        assertEquals(emptyList<HapticFeedbackType>(), screen.haptics)
    }

    @Test
    fun `an effect whose file takes longer than two seconds does not play, and makes room for the next`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.show()
        screen.setEffectFile(DOWNLOADING)
        repeat(3) { screen.tapByOther(NEWEST) }
        screen.draw(1)
        screen.tap(NEWEST)
        assertEquals(emptyList<Any>(), screen.effects.tapped)

        composeRule.mainClock.advanceTimeBy(LOAD_LIMIT_MILLIS)
        screen.drawUntil { screen.playing == 0 }
        screen.setEffectFile(DOWNLOADED)
        screen.draw(SOME_FRAMES)
        assertEquals(emptyList<Any>(), screen.actions.sent)

        screen.tap(NEWEST)
        assertEquals(1, screen.effects.tapped.size)
    }

    @Test
    fun `a tap on a message off screen, or in another chat, plays nothing`() {
        screen.state = chatOf(*Array(LINES) { text(NEWEST + LINES - it) }, emoji(NEWEST))
        screen.show()

        screen.tapByOther(NEWEST)
        screen.tapByOther(NEWEST + LINES, chatId = CHAT + 1)
        screen.draw(SOME_FRAMES)

        assertEquals(0, screen.playing)
        assertEquals(emptyList<Any>(), screen.actions.sent)
    }

    @Test
    fun `their tap plays nothing and says nothing while power saving holds stickers still`() {
        screen.still.value = true
        screen.show()

        screen.tapByOther(NEWEST)
        screen.draw(SOME_FRAMES)

        assertEquals(0, screen.playing)
        assertEquals(emptyList<Any>(), screen.actions.sent)
    }

    @Test
    fun `their fourth effect is left out, without telling them`() {
        screen.effects.answer = { WITH_EFFECT }
        screen.show()

        screen.tap(NEWEST)
        repeat(3) { screen.tapByOther(NEWEST) }
        screen.drawUntil { screen.actions.sent.size == 2 }

        assertEquals(3, screen.playing)
        screen.drawUntil { screen.playing == 0 }
        assertEquals(watching + watching, screen.actions.sent)
    }

    @Test
    fun `with typing status off their effect plays, and they are not told`() {
        screen.typingStatus.enabled.value = false
        screen.show()

        screen.tapByOther(NEWEST)
        screen.drawUntil { screen.playing == 1 }
        screen.drawUntil { screen.playing == 0 }

        assertEquals(emptyList<Any>(), screen.actions.sent)
    }

    @Test
    fun `an effect is three times its emoji, centred on it, and follows it while the list scrolls`() {
        screen.state = chatOf(text(NEWEST + 1), text(NEWEST + 2), emoji(NEWEST), *LINES_ABOVE)
        screen.show()
        screen.tapByOther(NEWEST)
        screen.drawUntil { screen.playing == 1 }
        val before = effectCenterY()
        assertEquals(before, emojiCenterY(), 1f)
        assertEquals(EFFECT_DP, effectBounds().width, 1f)

        composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput {
            swipeDown(startY = centerY, endY = centerY + SCROLL, durationMillis = 100)
        }
        composeRule.mainClock.advanceTimeByFrame()

        assertTrue("It scrolled", abs(effectCenterY() - before) > SCROLL / 2)
        assertEquals(emojiCenterY(), effectCenterY(), 1f)
    }

    @Test
    fun `an effect ends once its message is deleted`() =
        assertEndsWith { screen.state = chatOf(text(NEWEST + 1), *LINES_ABOVE) }

    @Test
    fun `an effect ends once its emoji is edited`() =
        assertEndsWith { screen.state = chatOf(text(NEWEST + 1), emoji(NEWEST, "👍"), *LINES_ABOVE) }

    @Test
    fun `an effect ends once its emoji is scrolled out of sight`() =
        assertEndsWith {
            composeRule.onNodeWithTag(MESSAGE_LIST_TEST_TAG).performTouchInput { swipeDown(durationMillis = 100) }
        }

    /** An effect plays above a line of text, and ends with [change], sooner than it would by itself. */
    private fun assertEndsWith(change: () -> Unit) {
        screen.state = chatOf(text(NEWEST + 1), emoji(NEWEST), *LINES_ABOVE)
        screen.show()
        screen.tapByOther(NEWEST)
        screen.drawUntil { screen.actions.sent.size == 1 }

        change()
        screen.draw(FEW_FRAMES)

        assertEquals(0, screen.playing)
    }

    @Test
    fun `nothing plays while messages are selected or something covers the chat, and what played ends`() {
        val covers: List<(Boolean) -> Unit> =
            listOf(
                { on -> screen.covered = on },
                { on -> screen.state = screen.state.copy(selection = SELECTION.takeIf { on }) },
            )
        screen.show()

        covers.forEach { cover ->
            screen.tapByOther(NEWEST)
            screen.drawUntil { screen.playing == 1 }
            cover(true)
            screen.draw(FEW_FRAMES)
            assertEquals(0, screen.playing)

            screen.tapByOther(NEWEST)
            screen.draw(FEW_FRAMES)
            assertEquals(0, screen.playing)
            cover(false)
            screen.draw(SOME_FRAMES)
        }
    }

    @Test
    fun `leaving the chat ends its effect, and the next visit plays again`() {
        screen.show()
        screen.tapByOther(NEWEST)
        screen.drawUntil { screen.actions.sent.size == 1 }

        screen.shows = false
        screen.draw(FEW_FRAMES)
        screen.tapByOther(NEWEST)
        screen.shows = true
        screen.draw(SOME_FRAMES)
        assertEquals(0, screen.playing)
        assertEquals(1, screen.actions.sent.size)

        // All three places are free again.
        repeat(3) { screen.tapByOther(NEWEST) }
        screen.drawUntil { screen.actions.sent.size == 4 }
    }

    @Test
    fun `an answer that comes once the emoji has gone plays nothing`() {
        screen.effects.answer = {
            screen.state = chatOf(text(NEWEST + 1))
            Outcome.Success(EFFECT)
        }
        screen.show()

        screen.tap(NEWEST)
        screen.draw(FEW_FRAMES)

        assertEquals(1, screen.effects.tapped.size)
        assertEquals(0, screen.playing)
    }

    private fun effectBounds() =
        composeRule.onNodeWithTag(EMOJI_EFFECT_TEST_TAG).fetchSemanticsNode().let {
            Rect(it.positionInRoot, it.size.toSize())
        }

    private fun effectCenterY() = effectBounds().center.y

    private fun emojiCenterY() =
        screen
            .row(NEWEST)
            .fetchSemanticsNode()
            .let { it.positionInRoot.y + it.size.height / 2f }

    private companion object {
        const val LINES = 40
        const val SOME_FRAMES = 20

        /** An effect plays for 30 frames. */
        const val FEW_FRAMES = 6
        const val SCROLL = 120f
        const val LOAD_LIMIT_MILLIS = 2_000L

        /** At one pixel per dp. */
        const val EFFECT_DP = 336f
        val LINES_ABOVE = Array(LINES) { text(it + 1L) }
        val DOWNLOADING = FileState.Downloading(downloadedSize = 1, size = 100, isActive = true)
        val SELECTION = MessageSelection(persistentSetOf(NEWEST), actions = persistentListOf())
    }
}
