package dev.kyralabs.pingogram.feature.chat.ui

import android.icu.text.BreakIterator
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.substring
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.ui.text.TEXT_BLOCK_TAG
import dev.kyralabs.pingogram.core.ui.text.TextBlock
import dev.kyralabs.pingogram.core.ui.text.codeBlockAt
import kotlinx.collections.immutable.toImmutableList

/**
 * Marks a bubble's text, laid out as [layout] holds, as one whose links, and code blocks and words where the user
 * [canCopy] it, a long press on its row finds ([partUnder]): asked only when a long press needs it, never while the
 * list scrolls (`docs/PERFORMANCE.md` §4).
 */
internal fun Modifier.textTarget(
    layout: TextLayoutHolder,
    canCopy: Boolean = false,
): Modifier = this then TextTargetElement(layout, canCopy)

/**
 * Marks a bot's button as a part a long press on its bubble's row finds ([partUnder]): one that opens [url] has the
 * link's actions, and its [pressed] source shows it pressed while they are open; one without ([url] null) has none.
 */
internal fun Modifier.buttonTarget(
    url: String?,
    pressed: MutableInteractionSource,
): Modifier = this then ButtonTargetElement(url, pressed)

/** The part drawn at [windowPosition] that is marked inside this node ([textTarget], [buttonTarget]); null for none. */
internal fun DelegatableNode.partUnder(windowPosition: Offset): PressedPart? {
    var part: PressedPart? = null
    traverseDescendants(PartTargetKey) { node ->
        part = (node as? PartTargetNode)?.partAt(windowPosition)
        if (part == null) TraverseDescendantsAction.ContinueTraversal else TraverseDescendantsAction.CancelTraversal
    }
    return part
}

/** The text at [windowPosition] inside this node that a mouse selects by dragging from there; null for none. */
internal fun DelegatableNode.textUnder(windowPosition: Offset): PressedPart.Text? {
    var text: PressedPart.Text? = null
    traverseDescendants(PartTargetKey) { node ->
        text = (node as? TextTargetNode)?.textFrom(windowPosition)
        if (text == null) TraverseDescendantsAction.ContinueTraversal else TraverseDescendantsAction.CancelTraversal
    }
    return text
}

/**
 * [text] as far as the finger or the mouse that started it reaches at [windowPosition], either way; null where it is
 * gone. Looked for each time: once selected, the text is laid out in a container of its own.
 */
internal fun DelegatableNode.reach(
    text: PressedPart.Text,
    windowPosition: Offset,
): PressedPart.Text? {
    var reached: PressedPart.Text? = null
    traverseDescendants(PartTargetKey) { node ->
        if (node is TextTargetNode && node.layout === text.layout) {
            reached = node.reach(text, windowPosition)
            TraverseDescendantsAction.CancelTraversal
        } else {
            TraverseDescendantsAction.ContinueTraversal
        }
    }
    return reached
}

private object PartTargetKey

private abstract class PartTargetNode :
    Modifier.Node(),
    TraversableNode {
    override val traverseKey: Any get() = PartTargetKey

    /** The part drawn at [windowPosition], or null. */
    abstract fun partAt(windowPosition: Offset): PressedPart?
}

private data class TextTargetElement(
    val layout: TextLayoutHolder,
    val canCopy: Boolean,
) : ModifierNodeElement<TextTargetNode>() {
    override fun create() = TextTargetNode(layout, canCopy)

    override fun update(node: TextTargetNode) {
        node.layout = layout
        node.canCopy = canCopy
    }
}

private class TextTargetNode(
    var layout: TextLayoutHolder,
    var canCopy: Boolean,
) : PartTargetNode(),
    CompositionLocalConsumerModifierNode,
    DrawModifierNode {
    /** The box of the code block that is held, null while none is. */
    private var held: Rect? = null

    /** Behind the text, over the block's own color: the highlight a selection has. */
    override fun ContentDrawScope.draw() {
        held?.let { drawRect(currentValueOf(LocalTextSelectionColors).backgroundColor, it.topLeft, it.size) }
        drawContent()
    }

    override fun partAt(windowPosition: Offset): PressedPart? {
        val result = layout.result?.takeIf { isAttached } ?: return null
        val coordinates = requireLayoutCoordinates()
        val position = coordinates.windowToLocal(windowPosition)
        return linkAt(position, result, coordinates) ?: codeAt(position, result) ?: wordAt(position, result)
    }

    private fun wordAt(
        position: Offset,
        result: TextLayoutResult,
    ): PressedPart? = if (canCopy) result.wordAt(position)?.let { PressedPart.Text(layout, it) } else null

    /** The text from [windowPosition] on, character by character; null outside it and where it may not be copied. */
    fun textFrom(windowPosition: Offset): PressedPart.Text? =
        near(windowPosition)
            ?.takeIf { canCopy && windowPosition in requireLayoutCoordinates().boundsInWindow() }
            ?.let { PressedPart.Text(layout, it, byWords = false) }

    /** The place between two characters nearest [windowPosition]. */
    private fun near(windowPosition: Offset): TextRange? =
        layout.result?.takeIf { isAttached }?.run {
            TextRange(getOffsetForPosition(requireLayoutCoordinates().windowToLocal(windowPosition)))
        }

    /** From what [text] selects to the word, or the place, nearest [windowPosition]. */
    fun reach(
        text: PressedPart.Text,
        windowPosition: Offset,
    ): PressedPart.Text? =
        near(windowPosition)?.let { place ->
            val to = layout.result?.takeIf { text.byWords }?.getWordBoundary(place.start) ?: place
            val selected = TextRange(minOf(text.selected.min, to.min), maxOf(text.selected.max, to.max))
            text.copy(selected = selected, isDragged = true)
        }

    /** The code block [position] is in, also beside its shorter lines. */
    private fun codeAt(
        position: Offset,
        result: TextLayoutResult,
    ): PressedPart? =
        result.takeIf { canCopy }?.codeBlockAt(position)?.let { block ->
            PressedPart.Code(block.code) { isHeld ->
                held = block.bounds.takeIf { isHeld }
                if (isAttached) invalidateDraw()
            }
        }

    /**
     * The link drawn at [position], on a character of it, not in the space beside a line, with a box on each of its
     * lines ([linkBoxes]).
     */
    private fun linkAt(
        position: Offset,
        result: TextLayoutResult,
        coordinates: LayoutCoordinates,
    ): PressedPart? =
        result.characterAt(position)?.let { at ->
            val links = result.layoutInput.text.getLinkAnnotations(at, at + 1)
            val link = links.firstOrNull { it.item is LinkAnnotation.Url }
            link?.let { linkBoxes(result, it, coordinates) }
        }
}

/** The character drawn at [position]; null beside the lines. */
private fun TextLayoutResult.characterAt(position: Offset): Int? {
    // The offset nearest the point is before the character under it, or after it in its right half.
    val offset = getOffsetForPosition(position)
    return listOf(offset, offset - 1).firstOrNull { it in layoutInput.text.indices && position in getBoundingBox(it) }
}

/**
 * The word drawn at [position], the one before a space, or a symbol or an emoji alone; null beside the lines and in a
 * spoiler that is still hidden.
 */
internal fun TextLayoutResult.wordAt(position: Offset): TextRange? {
    val text = layoutInput.text
    val at = characterAt(position)?.let { if (text[it].isWhitespace() && it > 0) it - 1 else it } ?: return null
    val isHidden = text.getStringAnnotations(TEXT_BLOCK_TAG, at, at + 1).any { it.item == TextBlock.SPOILER }
    val word = getWordBoundary(at)
    return when {
        isHidden || text[at].isWhitespace() -> null
        text.substring(word).codePoints().anyMatch(Character::isLetterOrDigit) -> word
        else -> text.text.symbolAt(at)
    }
}

/** The whole symbol, such as an emoji of several code points, that the character [at] is part of. */
private fun String.symbolAt(at: Int): TextRange {
    val symbols = BreakIterator.getCharacterInstance().apply { setText(this@symbolAt) }
    val end = symbols.following(at)
    return TextRange(symbols.previous(), end)
}

/**
 * [link] as [result] draws it, in the window as [coordinates] place it: a box on each line it is on, for its highlight,
 * and the box around them all, for its menu to open beside the whole link.
 */
private fun linkBoxes(
    result: TextLayoutResult,
    link: AnnotatedString.Range<LinkAnnotation>,
    coordinates: LayoutCoordinates,
): PressedPart.Link {
    val url = (link.item as LinkAnnotation.Url).url
    val boxes =
        (result.getLineForOffset(link.start)..result.getLineForOffset(link.end - 1)).mapNotNull { line ->
            lineBox(result, line, link.start, link.end)?.let { local ->
                Rect(coordinates.localToWindow(local.topLeft), coordinates.localToWindow(local.bottomRight))
            }
        }
    val around =
        Rect(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
    return PressedPart.Link(url, around, boxes.toImmutableList())
}

/**
 * The box of the characters from [start] to [end] on [line] of [result], as tall as the line; null for none. Each
 * character's own box, so a line's end, and text of either direction, count only where they are drawn.
 */
private fun lineBox(
    result: TextLayoutResult,
    line: Int,
    start: Int,
    end: Int,
): Rect? {
    val from = maxOf(start, result.getLineStart(line))
    val to = minOf(end, result.getLineEnd(line, visibleEnd = true))
    if (from >= to) return null
    val chars = (from until to).map { result.getBoundingBox(it) }
    return Rect(chars.minOf { it.left }, result.getLineTop(line), chars.maxOf { it.right }, result.getLineBottom(line))
}

private data class ButtonTargetElement(
    val url: String?,
    val pressed: MutableInteractionSource,
) : ModifierNodeElement<ButtonTargetNode>() {
    override fun create() = ButtonTargetNode(url, pressed)

    override fun update(node: ButtonTargetNode) {
        node.url = url
        node.pressed = pressed
    }
}

private class ButtonTargetNode(
    var url: String?,
    var pressed: MutableInteractionSource,
) : PartTargetNode() {
    override fun partAt(windowPosition: Offset): PressedPart? {
        if (!isAttached) return null
        val coordinates = requireLayoutCoordinates()
        val bounds = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
        return when {
            windowPosition !in bounds -> null
            else -> url?.let { PressedPart.Link(it, bounds, pressed = pressed) } ?: PressedPart.Inert
        }
    }
}
