package dev.kyralabs.pingogram.feature.chat.ui.search

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuEffects
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.attach.rememberAttachMenuState
import dev.kyralabs.pingogram.feature.chat.ui.composer.COMPOSER_BAR_TEST_TAG
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatBottomBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatSearchPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.voice.VoiceRecordingUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The edges of the search's bar and of the message bar it takes turns with (`docs/DESIGN_SYSTEM.md` §6, "In-chat
 * search"), which nothing in them draws past, though the bars themselves cut nothing off: the search's buttons and the
 * picked sender's chip, under the pointer and pressed, and both bars in every frame as they fade. The bars lie on a
 * color without green, which their shadows keep so, while everything in them has some.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h400dp-xhdpi", fontScale = 2f)
class ChatSearchBarCornersTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var search by mutableStateOf<ChatSearchUiState?>(null)
    private var layoutDirection by mutableStateOf(LayoutDirection.Ltr)
    private lateinit var menu: AttachMenuState

    /** The buttons for the date, the sender, and the older and newer results. */
    @Test
    fun `the search's buttons keep inside, highlighted and pressed`() =
        assertPressesKeepInside(ChatSearchPreviewData.found, pressable = 4)

    /** The date's button, the chip, and the older results' button: there are no newer ones. */
    @Test
    fun `the picked sender's chip keeps inside, highlighted and pressed`() =
        assertPressesKeepInside(ChatSearchPreviewData.withSender, pressable = 3)

    /** The buttons for the date and the sender, and "Try again", which wraps and makes the bar taller. */
    @Test
    fun `the button after a failure keeps inside, highlighted and pressed`() =
        assertPressesKeepInside(ChatSearchPreviewData.failed, pressable = 3)

    @Test
    fun `both bars keep inside as they fade`() {
        setBars(ComposerUiState.Available(canSchedule = true))

        assertFadesKeepInside()
    }

    @Test
    fun `both bars keep inside as they fade from and to a reply of several lines`() {
        setBars(ComposerUiState.Available(canSchedule = true, bar = REPLY), "Yes\nat seven\nby the lake")
        assertTrue("taller than one line", bars().single().size.height > with(composeRule.density) { 128.dp.toPx() })

        assertFadesKeepInside()
    }

    @Test
    fun `both bars keep inside as they fade from and to a locked recording`() {
        setBars(ComposerUiState.Available(canSchedule = true), recording = VoiceRecordingUiState(isLocked = true))

        assertFadesKeepInside()
    }

    @Test
    fun `the scrolled attach menu keeps inside as it closes in the fade`() {
        val options = AttachOption.entries.toImmutableList()
        setBars(ComposerUiState.Available(canSchedule = true, attachOptions = options))
        composeRule.runOnUiThread { menu.open() }
        composeRule.waitForIdle()
        composeRule
            .onNode(hasScrollAction() and !hasSetTextAction())
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
        composeRule.waitForIdle()

        assertFadesKeepInside()
        assertFalse("the menu closed", menu.isOpen)
    }

    private fun setBars(
        composer: ComposerUiState,
        text: String = "",
        recording: VoiceRecordingUiState? = null,
    ) {
        val content = ComposerText(FormattedText(text, persistentListOf()))
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                PingogramTheme(dynamicColor = false) {
                    menu = rememberAttachMenuState()
                    AttachMenuEffects(menu, composer, enabled = search == null && recording == null)
                    Box(Modifier.testTag(BEHIND).fillMaxSize().background(Color.Magenta), Alignment.BottomCenter) {
                        SearchBottomBarSlot(search, onEvent = {}, backProgress = { 0f }, focus = null) {
                            ChatBottomBar(
                                composer = composer,
                                text = content,
                                onSend = {},
                                onFocusChanged = {},
                                attachMenu = menu,
                                recording = recording,
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertKeepsInside("at rest")
    }

    /** Search opens and closes, with a sender picked, whose chip is the bar's largest part. */
    private fun assertFadesKeepInside() =
        listOf(ChatSearchPreviewData.withSender, null).forEach { next ->
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnUiThread { search = next }
            everyFrame(if (next == null) "search closes" else "search opens", FADE_FRAMES)
            assertEquals("the fade is over", 1, bars().size)
        }

    private fun assertPressesKeepInside(
        state: ChatSearchUiState,
        pressable: Int,
    ) {
        search = state
        setBars(ComposerUiState.Available(canSchedule = true))
        LayoutDirection.entries.forEach { direction ->
            composeRule.mainClock.autoAdvance = true
            layoutDirection = direction
            composeRule.waitForIdle()
            val nodes = composeRule.onAllNodes(hasClickAction() and isEnabled())
            assertEquals("what can be pressed", pressable, nodes.fetchSemanticsNodes().size)
            composeRule.mainClock.autoAdvance = false
            repeat(pressable) { assertPressKeepsInside(nodes[it], "$direction, node $it") }
        }
    }

    /** The highlight under the pointer fills what a touch's ripple can, which the test's clock does not draw. */
    private fun assertPressKeepsInside(
        node: SemanticsNodeInteraction,
        name: String,
    ) {
        val before = node.captureToImage().toPixelMap()
        node.performMouseInput { moveTo(center) }
        everyFrame("$name under the pointer", PRESS_FRAMES)
        val under = node.captureToImage().toPixelMap()
        assertFalse("$name: the highlight shows", before.buffer.contentEquals(under.buffer))
        node.performMouseInput { press() }
        everyFrame("$name pressed", PRESS_FRAMES)
        node.performMouseInput { cancel() }
        everyFrame("$name let go", PRESS_FRAMES)
    }

    private fun everyFrame(
        what: String,
        frames: Int,
    ) = repeat(frames) { frame ->
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertKeepsInside("$what, frame $frame")
    }

    private fun bars(): List<SemanticsNode> = composeRule.onAllNodesWithTag(COMPOSER_BAR_TEST_TAG).fetchSemanticsNodes()

    /** That what lies behind the bars shows in every pixel outside them, but for their own smoothed edges. */
    private fun assertKeepsInside(at: String) {
        val shapes = bars().map { it.outline() }
        val pixels = composeRule.onNodeWithTag(BEHIND).captureToImage().toPixelMap()
        val shows = { x: Int, y: Int -> pixels[x, y].green > NO_GREEN }
        val bar = shapes.first()
        assertTrue(
            "$at: the bar's own color shows",
            shows(((bar.left + bar.right) / 2).toInt(), bar.bottom.toInt() - 6),
        )
        val past =
            (0 until pixels.height).sumOf { y ->
                (0 until pixels.width).count { x ->
                    shows(x, y) && shapes.none { it.contains(Offset(x + 0.5f, y + 0.5f)) }
                }
            }
        assertEquals("$at: pixels of the bars' content outside them", 0, past)
    }

    /** The bar's outline and a pixel around it: its ends are half circles at one line, a little less round if taller. */
    private fun SemanticsNode.outline(): RoundRect =
        with(composeRule.density) {
            val radius = if (size.height == 64.dp.roundToPx()) 32.dp else 28.dp
            RoundRect(boundsInRoot.inflate(1f), CornerRadius(radius.toPx() + 1f))
        }

    private companion object {
        const val BEHIND = "behind"
        const val NO_GREEN = 0.01f

        /** Longer than the fade, and the height's spring. */
        const val FADE_FRAMES = 45

        /** About as long as a button takes to change its shape. */
        const val PRESS_FRAMES = 12
        val REPLY = ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain("Is the meetup still on?"))
    }
}
