package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withAnnotation
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.text.TEXT_BLOCK_TAG
import dev.kyralabs.pingogram.core.ui.text.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The parts with actions of their own under a long press ([textTarget], [buttonTarget], [onLongPress]'s
 * `onPressedPart`): a link of the text, where it is drawn, a code block that may be copied and a bot's button take the
 * press instead of the row; the text's other words leave it to the row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class LinkTargetTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val parts = mutableListOf<PressedPart>()
    private val rowPresses = mutableListOf<PressedRow>()
    private val linkButton = MutableInteractionSource()
    private val otherButton = MutableInteractionSource()

    private fun setRow() {
        val text =
            buildAnnotatedString {
                append("Read ")
                withLink(LinkAnnotation.Url(URL)) { append(URL) }
            }
        composeRule.setContent {
            val layout = remember { TextLayoutHolder() }
            Column(Modifier.onLongPress(onLongPress = { rowPresses += it }, onPressedPart = { parts += it })) {
                Text(
                    text = text,
                    modifier = Modifier.testTag(TEXT).textTarget(layout),
                    onTextLayout = { layout.result = it },
                )
                Box(Modifier.size(BUTTON_SIZE).testTag(LINK_BUTTON).buttonTarget(URL, linkButton))
                Box(Modifier.size(BUTTON_SIZE).testTag(BUTTON).buttonTarget(null, otherButton))
            }
        }
    }

    @Test
    fun `a long press on a link takes its actions alone, at the link`() {
        setRow()

        composeRule.onNodeWithTag(TEXT).performTouchInput { longClick(Offset(width - 2f, centerY)) }
        composeRule.waitForIdle()

        val link = parts.single() as PressedPart.Link
        assertEquals(URL, link.url)
        // Where the address is drawn: after "Read ", on its line.
        assertTrue(link.bounds.left > 0f && link.bounds.width > 0f && link.bounds.height > 0f)
        assertEquals(listOf<PressedRow>(), rowPresses)
    }

    @Test
    fun `a long press on the other words opens the row's actions`() {
        setRow()

        composeRule.onNodeWithTag(TEXT).performTouchInput { longClick(Offset(2f, centerY)) }
        composeRule.waitForIdle()

        assertEquals(listOf<PressedPart>(), parts)
        assertEquals(1, rowPresses.size)
    }

    @Test
    fun `a right click on a link takes its actions alone too`() {
        setRow()

        composeRule.onNodeWithTag(TEXT).performMouseInput { rightClick(Offset(width - 2f, centerY)) }
        composeRule.waitForIdle()

        assertEquals(URL, (parts.single() as PressedPart.Link).url)
        assertEquals(listOf<PressedRow>(), rowPresses)
    }

    @Test
    fun `a link over several lines is highlighted on each, its menu beside them all`() {
        var layout: TextLayoutResult? = null
        composeRule.setContent {
            val holder = remember { TextLayoutHolder() }
            val text = buildAnnotatedString { withLink(LinkAnnotation.Url(LONG_URL)) { append(LONG_URL) } }
            Column(
                Modifier.width(NARROW).onLongPress(onLongPress = { rowPresses += it }, onPressedPart = { parts += it }),
            ) {
                Text(
                    text = text,
                    modifier = Modifier.testTag(TEXT).textTarget(holder),
                    onTextLayout = {
                        holder.result = it
                        layout = it
                    },
                )
            }
        }

        composeRule.onNodeWithTag(TEXT).performTouchInput { longClick(Offset(2f, 2f)) }
        composeRule.waitForIdle()

        val result = requireNotNull(layout)
        val link = parts.single() as PressedPart.Link
        assertTrue(result.lineCount >= MIN_LINES)
        assertEquals(result.lineCount, link.highlight.size)
        link.highlight.forEachIndexed { line, box ->
            assertEquals(result.getLineBottom(line) - result.getLineTop(line), box.height, HALF_PIXEL)
        }
        val boxes = link.highlight
        assertEquals(boxes.first().top, link.bounds.top, HALF_PIXEL)
        assertEquals(boxes.last().bottom, link.bounds.bottom, HALF_PIXEL)
        assertEquals(boxes.maxOf { it.right }, link.bounds.right, HALF_PIXEL)
    }

    @Test
    fun `a long press on a link button takes its actions, and on another button nothing`() {
        setRow()

        composeRule.onNodeWithTag(LINK_BUTTON).performTouchInput { longClick() }
        composeRule.onNodeWithTag(BUTTON).performTouchInput { longClick() }
        composeRule.waitForIdle()

        val link = parts.first() as PressedPart.Link
        assertEquals(URL, link.url)
        assertSame(linkButton, link.pressed)
        assertEquals(listOf<Rect>(), link.highlight)
        assertEquals(PressedPart.Inert, parts.last())
        assertEquals(listOf<PressedRow>(), rowPresses)
    }

    @Test
    fun `holding a code block copies all of it, also beside its shorter lines, and shows it held meanwhile`() {
        val block = setCode(canCopy = true)
        val before = pixelAt(block.bottomRight)

        composeRule.onNodeWithTag(TEXT).performTouchInput { down(block.bottomRight) }
        composeRule.mainClock.advanceTimeBy(HOLD_MILLIS)
        composeRule.waitForIdle()

        assertEquals(CODE, (parts.single() as PressedPart.Code).code)
        assertEquals(listOf<PressedRow>(), rowPresses)
        assertNotEquals(before, pixelAt(block.bottomRight))
        composeRule.onNodeWithTag(TEXT).performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(before, pixelAt(block.bottomRight))
    }

    @Test
    fun `a code block that may not be copied leaves the press to the row, and so does a right click`() {
        val block = setCode(canCopy = false)
        composeRule.onNodeWithTag(TEXT).performTouchInput { longClick(block.center) }
        assertEquals(1, rowPresses.size)

        canCopy = true
        composeRule.onNodeWithTag(TEXT).performMouseInput { rightClick(block.center) }
        composeRule.waitForIdle()

        assertEquals(listOf<PressedPart>(), parts)
        assertEquals(2, rowPresses.size)
    }

    @Test
    fun `a word is found under the finger, a symbol alone, and nothing beside the line or in a hidden spoiler`() {
        val text =
            buildAnnotatedString {
                append("Meet me \uD83D\uDC69\u200D\uD83D\uDE80 at ")
                withAnnotation(TEXT_BLOCK_TAG, TextBlock.SPOILER) { append("noon") }
            }
        var layout: TextLayoutResult? = null
        composeRule.setContent { Text(text, onTextLayout = { layout = it }) }
        composeRule.waitForIdle()
        val result = requireNotNull(layout)

        fun wordAt(char: Int) = result.wordAt(result.getBoundingBox(char).center)?.let(text::subSequence)?.text

        assertEquals("Meet", wordAt(0))
        assertEquals("the space after a word belongs to it", "Meet", wordAt(4))
        assertEquals("\uD83D\uDC69\u200D\uD83D\uDE80", wordAt(8))
        assertNull(wordAt(text.length - 1))
        assertNull(result.wordAt(Offset(result.size.width + 1f, result.size.height / 2f)))
    }

    private var canCopy by mutableStateOf(false)

    /** Shows words over a code block, a long line and a short one, and returns where the block is in the text. */
    private fun setCode(canCopy: Boolean): Rect {
        this.canCopy = canCopy
        val holder = TextLayoutHolder()
        val text =
            buildAnnotatedString {
                append("Run\n")
                withAnnotation(TEXT_BLOCK_TAG, TextBlock.PRE) { append(CODE) }
            }
        composeRule.setContent {
            Column(Modifier.onLongPress(onLongPress = { rowPresses += it }, onPressedPart = { parts += it })) {
                Text(
                    text = text,
                    modifier = Modifier.testTag(TEXT).textTarget(holder, this@LinkTargetTest.canCopy),
                    onTextLayout = { holder.result = it },
                )
            }
        }
        composeRule.waitForIdle()
        return requireNotNull(holder.result).run {
            Rect(0f, getLineTop(1), getLineRight(1), getLineBottom(2)).deflate(INSET)
        }
    }

    private fun pixelAt(at: Offset): Color =
        composeRule.onNodeWithTag(TEXT).captureToImage().toPixelMap()[at.x.toInt(), at.y.toInt()]

    private companion object {
        const val TEXT = "text"
        const val LINK_BUTTON = "link_button"
        const val BUTTON = "button"
        const val URL = "https://example.com"
        const val LONG_URL = "https://developer.android.com/jetpack/androidx/releases/compose-material3"
        const val MIN_LINES = 3
        const val HALF_PIXEL = 0.5f
        const val CODE = "val answer = 42\nanswer"

        /** Past the long-press timeout (400 ms). */
        const val HOLD_MILLIS = 1_000L

        /** From the block's edges to a point in it. */
        const val INSET = 2f
        val NARROW = 120.dp
        val BUTTON_SIZE = 48.dp
    }
}
