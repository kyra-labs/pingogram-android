package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.feature.chat.ui.TallMessage.Span
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The conversation's blur behind the floating message menu ([blurBehindMenu], `docs/DESIGN_SYSTEM.md` §6 "Message
 * actions"): one blurred picture that fades in over the sharp one. The content is two halves, one white and one black
 * unless told otherwise, and a dp is a pixel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class BlurBehindMenuTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val lift = MessageLiftState()
    private var right by mutableStateOf(Color.Black)
    private var side by mutableStateOf(SIDE)
    private var draws = 0
    private val window = LiftedWindow(row = null, overscroll = null) { 1f }

    private fun setContent(blurs: Modifier) =
        composeRule.setContent {
            Box(
                Modifier.size(side.dp).testTag(CONTENT).then(blurs).drawBehind {
                    draws++
                    drawRect(Color.White)
                    drawRect(right, Offset(size.width / 2, 0f), Size(size.width / 2, size.height))
                },
            )
        }

    /** How bright the content's middle row is, left to right, as the menu shows [shown] of its way. */
    private fun rowAt(shown: Float): List<Float> {
        lift.visibility = shown
        Snapshot.sendApplyNotifications()
        val pixels = composeRule.onNodeWithTag(CONTENT).captureToImage().toPixelMap()
        return (0 until pixels.width).map { pixels[it, pixels.height / 2].red }
    }

    private fun assertClose(
        expected: List<Float>,
        actual: List<Float>,
    ) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEachIndexed { x, (e, a) -> assertEquals("at $x", e, a, ONE_LEVEL) }
    }

    @Test
    fun `the blurred content fades in over the sharp one, blurred by the same radius all the way`() {
        setContent(Modifier.blurBehindMenu(lift, RADIUS))
        val sharp = rowAt(0f)
        val blurred = rowAt(1f)
        assertEquals(setOf(0f, 1f), sharp.toSet())
        assertTrue("nothing is blurred", blurred[SIDE / 2 - 2] < 0.9f)

        for (shown in listOf(0.25f, 0.5f, 0.75f)) {
            val mixed = sharp.zip(blurred) { s, b -> s + (b - s) * shown }
            // The renderer of these tests lets the blur fade at the content's edges, where the GPU clamps it.
            assertClose(mixed.drop(EDGE).dropLast(EDGE), rowAt(shown).drop(EDGE).dropLast(EDGE))
        }
        assertClose(blurred, rowAt(1f))
        assertClose(sharp, rowAt(0f))
    }

    @Test
    fun `no frame of the fade records the content again`() {
        setContent(Modifier.blurBehindMenu(lift, RADIUS))
        rowAt(0f)
        draws = 0

        (FADE + FADE.reversed()).forEach(::rowAt)

        assertEquals(0, draws)
    }

    @Test
    fun `the blurred content is recorded as the menu opens and never again, the sharp one not once it is covered`() {
        // Without a layer of the content's own, so that each recording of it runs its draw.
        setContent(Modifier.fadeToBlurred(lift, RADIUS))
        rowAt(0f)

        val recorded =
            (FADE + FADE.reversed().drop(1) + 0f).map {
                draws = 0
                rowAt(it)
                draws
            }

        assertEquals(listOf(2, 1, 1, 0, 1, 1, 1, 1), recorded)
    }

    @Test
    fun `what changes behind the open menu changes in the blur, and so does its size`() {
        setContent(Modifier.blurBehindMenu(lift, RADIUS))
        rowAt(0f)
        assertEquals(0f, rowAt(1f)[SIDE * 3 / 4], ONE_LEVEL)

        right = Color.White
        assertEquals(1f, rowAt(1f)[SIDE * 3 / 4], ONE_LEVEL)

        side = SIDE * 2
        composeRule.waitForIdle()
        val wider = rowAt(1f)
        assertEquals(SIDE * 2, wider.size)
        assertEquals(1f, wider[SIDE], ONE_LEVEL)
    }

    @Test
    fun `a message hides under its floating copy and shows again without another recording`() {
        setMessage()
        val shown = rowAt(0f)
        assertEquals(setOf(1f), shown.toSet())
        draws = 0

        lift.showCopy(window)
        assertEquals(setOf(0f), rowAt(0f).toSet())
        assertEquals("Hidden before the menu shows", 0, draws)

        rowAt(1f)
        assertEquals("The blurred content", 1, draws)

        lift.showCopy(null)
        assertEquals(1f, rowAt(1f)[SIDE / 2], ONE_LEVEL)
        assertEquals("Shown again behind the open menu", 1, draws)
    }

    @Test
    fun `a message taller than its room stays under its floating copy, which fades in over it`() {
        setMessage()
        val screen = Span(0, SIDE)

        window.tall = TallMessage(whole = screen, shown = screen, room = Span(0, EDGE))
        lift.showCopy(window)

        assertEquals(setOf(1f), rowAt(0f).toSet())
    }

    /** A white message as large as the page, which is black, lifted. */
    private fun setMessage() {
        val opener = ActionsOpener(MESSAGE, {}, NoHaptics, lift, BubblePress(snap()))
        val row = Modifier.size(SIDE.dp).hiddenUnderCopy(opener).drawBehind { drawRect(Color.White) }
        composeRule.setContent {
            val page =
                Modifier.fadeToBlurred(lift, RADIUS).drawBehind {
                    draws++
                    drawRect(Color.Black)
                }
            Box(Modifier.testTag(CONTENT).then(page)) { Box(row) }
        }
        lift.lift(MESSAGE, PressedRow(Rect(Offset.Zero, Size(1f, 1f)), at = 0f))
    }

    @Test
    @Config(sdk = [30])
    fun `before Android 12 nothing is blurred`() {
        setContent(Modifier.blurBehindMenu(lift, RADIUS))

        assertClose(rowAt(0f), rowAt(1f))
    }

    private companion object {
        const val CONTENT = "content"
        const val MESSAGE = 7L
        const val SIDE = 80
        const val EDGE = 20
        const val ONE_LEVEL = 1.5f / 255
        val RADIUS = 6.dp

        val NoHaptics =
            object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
            }

        /** How far the menu shows in some frames of its fade. */
        val FADE = listOf(0.25f, 0.5f, 0.75f, 1f)
    }
}
