package dev.kyralabs.pingogram.core.ui.sticker

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import dev.kyralabs.pingogram.core.ui.transition.focusedUnless
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * TDLib file [fileId], an animated (TGS) sticker, played once in this composable's size as an effect over the
 * [AnimatedSticker] whose owner is [over] (`docs/PERFORMANCE.md` §4): from its first frame to its last, whether or not
 * stickers loop. [onStart] runs once its first frame is on screen, and [onEnd] once it is over, or at once where it may
 * not play ([StickerEffectPlayer]); neither runs once it has left the composition. Decorative; it takes no touches.
 */
@Composable
fun StickerEffect(
    stickers: AnimatedStickers,
    fileId: Int,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    over: Any? = null,
    onStart: () -> Unit = {},
) {
    Spacer(modifier.graphicsLayer().then(StickerEffectElement(stickers, fileId, over, onStart, onEnd)))
}

/** Whether a [StickerEffect] may play: animations are on, and power saving does not hold stickers still. */
@Composable
fun AnimatedStickers.playEffects(): Boolean {
    val heldStill by still.collectAsStateWithLifecycle()
    return animate && !heldStill && !isReducedMotion()
}

/**
 * Plays the [AnimatedSticker] of [owner] once more from its start if it rests, played through with looping off; one
 * that plays, waits for a place or holds still is left as it is.
 */
fun AnimatedStickers.replay(owner: Any) {
    replays.tryEmit(owner)
}

private data class StickerEffectElement(
    val stickers: AnimatedStickers,
    val fileId: Int,
    val over: Any?,
    val onStart: () -> Unit,
    val onEnd: () -> Unit,
) : ModifierNodeElement<StickerEffectNode>() {
    override fun create() = StickerEffectNode(this)

    override fun update(node: StickerEffectNode) = node.update(this)

    override fun InspectorInfo.inspectableProperties() {
        name = "stickerEffect"
        properties["fileId"] = fileId
    }
}

/** Plays the effect from the moment it is attached and has a size; a change of size after only scales what it draws. */
private class StickerEffectNode(
    private var effect: StickerEffectElement,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean get() = false

    private var size = IntSize.Zero
    private var frame: ImageBitmap? = null
    private var job: Job? = null

    /** Counts the draws, which tell the player that its last frame reached the screen. */
    private val draws = MutableStateFlow(0L)

    fun update(effect: StickerEffectElement) {
        val same = effect.stickers == this.effect.stickers && effect.fileId == this.effect.fileId
        this.effect = effect
        if (same) return
        job?.cancel()
        job = null
        show(null)
        start()
    }

    override fun onRemeasured(size: IntSize) {
        this.size = size
        start()
    }

    override fun onDetach() {
        // The node's coroutine scope is cancelled with it.
        job = null
        frame = null
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        frame?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
        draws.value++
    }

    private fun start() {
        if (job == null && size.width > 0 && size.height > 0) job = coroutineScope.launch { play() }
    }

    private suspend fun play() {
        val window = currentValueOf(LocalWindowInfo).focusedUnless(currentValueOf(LocalAnimationsPaused))
        StickerEffectPlayer(effect.stickers, effect.fileId, effect.over, draws, ::show)
            .play(size, window, onStart = { effect.onStart() })
        show(null)
        effect.onEnd()
    }

    private fun show(bitmap: ImageBitmap?) {
        frame = bitmap
        invalidateDraw()
    }
}
