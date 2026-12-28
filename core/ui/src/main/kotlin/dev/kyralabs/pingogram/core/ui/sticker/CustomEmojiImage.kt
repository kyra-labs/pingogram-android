package dev.kyralabs.pingogram.core.ui.sticker

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.focusedUnless
import kotlinx.coroutines.CoroutineScope

/**
 * Custom emoji [customEmojiId] on its own (a reaction's), drawn by [renderer] as texts draw theirs (`customEmoji`):
 * its picture in the largest square this composable's size holds, centred, in [tint] where it takes the text's color;
 * [placeholder] until it is there, and where it never loads. A newly loaded emoji or a new frame redraws only its own
 * graphics layer. An animated one [playsTwice] (an emoji status), or as custom emoji in texts play; the former plays on
 * where its content moves to another place (`movableContentOf`), rather than from the start. Decorative: the component
 * around it describes it.
 */
@Composable
fun CustomEmojiImage(
    renderer: CustomEmojiRenderer,
    customEmojiId: Long,
    tint: ColorProducer,
    modifier: Modifier = Modifier,
    playsTwice: Boolean = false,
    placeholder: DrawScope.() -> Unit = {},
) {
    // The composition's scope lasts through a move, which ends the node's own.
    val turns = if (playsTwice) rememberCoroutineScope() else null
    val image = CustomEmojiImageElement(renderer, customEmojiId, tint, turns, placeholder)
    Spacer(modifier.graphicsLayer().then(image))
}

private data class CustomEmojiImageElement(
    val renderer: CustomEmojiRenderer,
    val customEmojiId: Long,
    val tint: ColorProducer,
    val turns: CoroutineScope?,
    val placeholder: DrawScope.() -> Unit,
) : ModifierNodeElement<CustomEmojiImageNode>() {
    override fun create() = CustomEmojiImageNode(renderer, customEmojiId, tint, turns, placeholder)

    override fun update(node: CustomEmojiImageNode) = node.update(renderer, customEmojiId, tint, turns, placeholder)

    override fun InspectorInfo.inspectableProperties() {
        name = "customEmojiImage"
        properties["customEmojiId"] = customEmojiId
    }
}

/**
 * Keeps the emoji's picture in [CustomEmojiFrames], brought in line with its size and the renderer's custom emoji
 * whenever it is measured and whenever the custom emoji change (read in [observeReads]), before it draws, so a cached
 * picture shows in its first frame. With [turns] it is an emoji status, which plays there twice and keeps its picture
 * while it moves.
 */
private class CustomEmojiImageNode(
    private var renderer: CustomEmojiRenderer,
    private var customEmojiId: Long,
    private var tint: ColorProducer,
    private var turns: CoroutineScope?,
    private var placeholder: DrawScope.() -> Unit,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    ObserverModifierNode,
    CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean get() = false

    private val frames = CustomEmojiFrames(::invalidateDraw)
    private var side = 0
    private var syncedSide = 0
    private var syncedEmoji: CustomEmoji? = null

    fun update(
        renderer: CustomEmojiRenderer,
        customEmojiId: Long,
        tint: ColorProducer,
        turns: CoroutineScope?,
        placeholder: DrawScope.() -> Unit,
    ) {
        this.tint = tint
        this.placeholder = placeholder
        if (renderer != this.renderer || customEmojiId != this.customEmojiId || turns != this.turns) {
            this.renderer = renderer
            this.customEmojiId = customEmojiId
            this.turns = turns
            reset()
        }
        invalidateDraw()
    }

    // Attached again after a move, it reads the custom emoji anew.
    override fun onAttach() {
        if (side > 0) follow()
    }

    override fun onDetach() {
        if (turns == null) reset()
    }

    override fun onReset() = reset()

    override fun onRemeasured(size: IntSize) {
        side = minOf(size.width, size.height)
        follow()
    }

    override fun onObservedReadsChanged() = follow()

    /** Syncs now, and again when the renderer's custom emoji change. */
    private fun follow() {
        if (!isAttached) return
        var changed = false
        observeReads { changed = sync(side) }
        if (changed) invalidateDraw()
    }

    private fun reset() {
        frames.clear()
        syncedSide = 0
        syncedEmoji = null
    }

    /** Brings [frames] in line with the emoji at [side] pixels, if either changed; whether its picture changed. */
    private fun sync(side: Int): Boolean {
        val emoji = renderer.emoji[customEmojiId]
        if (side == syncedSide && emoji === syncedEmoji) return false
        syncedSide = side
        syncedEmoji = emoji
        val known = if (emoji == null) emptyMap() else mapOf(customEmojiId to emoji)
        val windowInfo = currentValueOf(LocalWindowInfo).focusedUnless(currentValueOf(LocalAnimationsPaused))
        val lifecycle = if (turns != null) currentValueOf(LocalLifecycleOwner).lifecycle else null
        return frames.sync(
            renderer,
            mapOf(customEmojiId to side),
            known,
            turns ?: coroutineScope,
            windowInfo,
            lifecycle,
        )
    }

    override fun ContentDrawScope.draw() {
        sync(side)
        val frame = frames.frame(customEmojiId)
        if (frame == null) {
            placeholder()
        } else {
            val side = minOf(size.width, size.height).toInt()
            drawImage(
                image = frame,
                dstOffset = IntOffset(((size.width - side) / 2).toInt(), ((size.height - side) / 2).toInt()),
                dstSize = IntSize(side, side),
                colorFilter = if (frames.isRepainted(customEmojiId)) repaintFilter(tint()) else null,
            )
        }
        frames.drawn()
    }
}
