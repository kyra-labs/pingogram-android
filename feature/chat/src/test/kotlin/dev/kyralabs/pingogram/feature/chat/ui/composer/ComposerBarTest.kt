package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.bot.ComposerBotButton
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.SendAsPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The composer's one floating bar (`docs/DESIGN_SYSTEM.md` §6 Composer): it takes every touch on it, grows to six lines
 * (four from 200% font) and then scrolls, and its corners ease from 32 to 28 dp on a spring as it grows past one line.
 * With the strip of a reply it grows and shrinks as one piece, and screen readers reach that strip first.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ComposerBarTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var composer by mutableStateOf(AVAILABLE)
    private var botHint by mutableStateOf("")
    private val text = ComposerText(FormattedText("", persistentListOf()))
    private var behind = 0

    private fun setComposer() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Box(Modifier.fillMaxSize().testTag(SCREEN).clickable { behind++ }, Alignment.BottomCenter) {}
                Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { Composer() }
            }
        }
    }

    @Composable
    private fun Composer() {
        ChatBottomBar(
            composer = composer,
            text = text,
            onSend = {},
            onFocusChanged = {},
            modifier = Modifier.testTag(BAR),
            bots = BotInput(reply = BotReplyUiState(placeholder = botHint)),
        )
    }

    @Test
    fun `no touch on the bar reaches the messages behind it, one above it does`() {
        setComposer()
        val inset = with(composeRule.density) { 12.dp.toPx() }
        val between = with(composeRule.density) { 62.dp.toPx() }

        // In the bar's padding at its corner, its edge and between its buttons.
        listOf(
            { size: Size -> Offset(size.width / 2, inset) },
            { size: Size -> Offset(size.width - between, size.height / 2) },
            { size: Size -> Offset(size.width / 2, size.height - inset) },
        ).forEach { at ->
            composeRule.onNodeWithTag(BAR).performTouchInput { click(at(Size(width.toFloat(), height.toFloat()))) }
        }
        assertEquals(0, behind)

        composeRule.onNodeWithTag(SCREEN).performTouchInput { click(Offset(centerX, height / 4f)) }
        assertEquals(1, behind)
    }

    @Test
    fun `the field grows to six lines, then scrolls`() {
        setComposer()

        assertTrue(fieldHeight(lines = 5) < fieldHeight(lines = 6))
        assertEquals(fieldHeight(lines = 6), fieldHeight(lines = 12))
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font the field grows to four lines, then scrolls`() {
        setComposer()

        assertTrue(fieldHeight(lines = 3) < fieldHeight(lines = 4))
        assertEquals(fieldHeight(lines = 4), fieldHeight(lines = 12))
    }

    @Test
    @Config(qualifiers = SMALL_PHONE, fontScale = 2f)
    fun `an empty field stays one line tall, also with a bot's long hint, which screen readers get whole`() {
        composer = FULLEST
        setComposer()
        val oneLine = fieldHeight(lines = 1)
        composeRule.runOnIdle { text.state.edit { replace(0, length, "") } }

        composeRule.waitForIdle()
        assertEquals(oneLine, field().size.height)

        composeRule.runOnIdle { botHint = BOT_HINT }
        composeRule.waitForIdle()
        assertEquals(oneLine, field().size.height)
        assertTrue(field().config[SemanticsProperties.Text].any { it.text == BOT_HINT })
    }

    private fun field(): SemanticsNode = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode()

    private fun fieldHeight(lines: Int): Int {
        composeRule.runOnIdle {
            text.state.edit {
                replace(0, length, List(lines) { "line" }.joinToString("\n"))
                placeCursorAtEnd()
            }
        }
        composeRule.waitForIdle()
        return field().size.height
    }

    @Test
    fun `past one line the corners ease from 32 to 28 dp, and a bar that opens taller starts there`() {
        lateinit var shape: BarShape
        lateinit var opened: BarShape
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                shape = rememberBarShape()
                opened = rememberBarShape()
            }
        }
        composeRule.runOnIdle {
            shape.onHeight(ONE_LINE.px())
            opened.onHeight(TALLER.px())
        }
        composeRule.waitForIdle()
        assertEquals(32f, shape.corner(), TOLERANCE)
        assertEquals(28f, opened.corner(), TOLERANCE)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { shape.onHeight(TALLER.px()) }
        val corners =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                shape.corner()
            }

        assertTrue("corners per frame: $corners", corners.count { it > 28.5f && it < 31.5f } >= 2)
        assertEquals(28f, corners.last(), TOLERANCE)
    }

    private fun Int.px(): Int = with(composeRule.density) { this@px.dp.roundToPx() }

    private fun BarShape.corner(): Float {
        val size = Size(400.px().toFloat(), 200.px().toFloat())
        val outline = createOutline(size, LayoutDirection.Ltr, composeRule.density) as Outline.Rounded
        return outline.roundRect.topLeftCornerRadius.x / composeRule.density.density
    }

    @Test
    fun `screen readers go through the bar from the emoji button to the voice button`() {
        setComposer()
        val order = listOf(named(R.string.panel_open), field(), named(R.string.attach), named(R.string.voice_record))

        assertEquals(order.drop(1).map { it.id }, order.dropLast(1).map { it.next() })
    }

    @Test
    fun `with a reply, screen readers start at its strip, then go on to the emoji button`() {
        composer = REPLYING
        setComposer()
        val strip = composeRule.onNodeWithText(SENDER).fetchSemanticsNode()

        val order = listOf(strip, named(R.string.composer_reply_cancel), named(R.string.panel_open))

        assertEquals(order.drop(1).map { it.id }, order.dropLast(1).map { it.next() })
    }

    @Test
    fun `the bar grows and shrinks with the reply strip as one piece, the field staying in place`() {
        setComposer()
        composeRule.waitForIdle()
        val oneLine = barHeight()
        val fieldTop = field().positionInRoot.y

        composeRule.mainClock.autoAdvance = false
        val growing = heightsAfter { composer = REPLYING }
        val shrinking = heightsAfter { composer = AVAILABLE }

        val full = growing.last()
        assertTrue("it grows in between: $growing", growing.count { it in oneLine + 1..<full } >= 2)
        assertTrue("it shrinks in between: $shrinking", shrinking.count { it in oneLine + 1..<full } >= 2)
        assertEquals(oneLine, shrinking.last())
        assertEquals(fieldTop, field().positionInRoot.y)
    }

    /** The composer's height in each frame after [change]. */
    private fun heightsAfter(change: () -> Unit): List<Int> {
        composeRule.runOnUiThread(change)
        return List(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            barHeight()
        }
    }

    private fun barHeight(): Int =
        composeRule
            .onNodeWithTag(BAR)
            .fetchSemanticsNode()
            .size.height

    private fun named(id: Int): SemanticsNode =
        composeRule
            .onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(id))
            .fetchSemanticsNode()

    /** The id of the node screen readers move to after this one. */
    private fun SemanticsNode.next(): Int {
        val root = composeRule.onRoot().fetchSemanticsNode().root as ViewRootForTest
        root.forceAccessibilityForTesting(true)
        val provider = root.view.accessibilityNodeProvider
        val info = checkNotNull(provider.createAccessibilityNodeInfo(id))
        provider.addExtraDataToAccessibilityNodeInfo(id, info, TRAVERSAL_BEFORE, null)
        return info.extras.getInt(TRAVERSAL_BEFORE, -1)
    }

    private companion object {
        val AVAILABLE =
            ComposerUiState.Available(canSchedule = true, attachOptions = persistentListOf(AttachOption.File))
        const val SENDER = "Ada Lovelace"
        val REPLYING =
            AVAILABLE.copy(
                bar = ComposerBar.Reply(1, UiText.Plain(SENDER), UiText.Plain("Is the meetup still on?")),
            )

        /** Where the bar has the least room for the field: with the send-as avatar and a bot's button. */
        val FULLEST =
            (SendAsPreviewData.groupChat.composer as ComposerUiState.Available).copy(bot = ComposerBotButton.Commands)
        const val BOT_HINT = "Type the number of your order, then the street and the city"
        const val SMALL_PHONE = "w360dp-h740dp-xxhdpi"
        const val BAR = "composer"
        const val SCREEN = "screen"
        const val ONE_LINE = 64
        const val TALLER = 200
        const val FRAMES = 60
        const val TOLERANCE = 0.1f

        /** Compose's test-only extra: the node that follows in the reading order. */
        const val TRAVERSAL_BEFORE = "android.view.accessibility.extra.EXTRA_DATA_TEST_TRAVERSALBEFORE_VAL"
    }
}
