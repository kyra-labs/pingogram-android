package dev.kyralabs.pingogram.core.ui.sticker

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.isSpecified
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Custom emoji [customEmojiId] as a pattern beside this composable, behind its content (a profile header's background
 * emoji, `docs/DESIGN_SYSTEM.md` §13.12): copies to its start and end, within its height, smaller and fainter away
 * from it, each in [color]'s single color. One picture that never plays (an animated emoji's first frame), loaded once
 * at the largest copy's size and kept by [renderer]'s caches; drawn in the draw phase, so nothing runs on screen or
 * off it. Decorative: it adds no semantics.
 *
 * With [side] the copies are where a composable that large in this one's middle would have them, so they stay as they
 * are while this one grows. They are as opaque as [alpha] says, read in the draw phase.
 */
fun Modifier.customEmojiPattern(
    renderer: CustomEmojiRenderer,
    customEmojiId: Long,
    color: ColorProducer,
    side: Dp = Dp.Unspecified,
    alpha: () -> Float = OPAQUE,
): Modifier = this then CustomEmojiPatternElement(renderer, customEmojiId, color, side, alpha)

private data class CustomEmojiPatternElement(
    val renderer: CustomEmojiRenderer,
    val customEmojiId: Long,
    val color: ColorProducer,
    val side: Dp,
    val alpha: () -> Float,
) : ModifierNodeElement<CustomEmojiPatternNode>() {
    override fun create() = CustomEmojiPatternNode(this)

    override fun update(node: CustomEmojiPatternNode) = node.update(this)

    override fun InspectorInfo.inspectableProperties() {
        name = "customEmojiPattern"
        properties["customEmojiId"] = customEmojiId
    }
}

/**
 * Loads the pattern's picture whenever it is measured and whenever the renderer's custom emoji change (read in
 * [observeReads]); a picture the caches hold shows in the first frame.
 */
private class CustomEmojiPatternNode(
    private var pattern: CustomEmojiPatternElement,
) : Modifier.Node(),
    DrawModifierNode,
    LayoutAwareModifierNode,
    ObserverModifierNode {
    override val shouldAutoInvalidate: Boolean get() = false

    private var measured = IntSize.Zero
    private var side = 0
    private var picture: ImageBitmap? = null
    private var loadedEmoji: CustomEmoji? = null
    private var loadedSize = 0
    private var loading: Job? = null
    private var filterColor = Color.Unspecified
    private var filter: ColorFilter? = null

    fun update(pattern: CustomEmojiPatternElement) {
        val before = this.pattern
        this.pattern = pattern
        if (pattern.renderer != before.renderer || pattern.customEmojiId != before.customEmojiId) reset()
        onRemeasured(measured)
        invalidateDraw()
    }

    // What it shows stays through a move to another place in the layout (`movableContentOf`).
    override fun onDetach() {
        if (picture == null) reset()
    }

    override fun onRemeasured(size: IntSize) {
        measured = size
        val own = pattern.side
        side = if (own.isSpecified) with(requireDensity()) { own.roundToPx() } else minOf(size.width, size.height)
        follow()
    }

    override fun onObservedReadsChanged() = follow()

    /** Loads the picture now if the emoji or the size changed, and again when the renderer's custom emoji change. */
    private fun follow() {
        if (!isAttached) return
        var emoji: CustomEmoji? = null
        observeReads { emoji = pattern.renderer.emoji[pattern.customEmojiId] }
        val sizePx = (side * LARGEST_SCALE).roundToInt()
        emoji?.takeIf { sizePx > 0 && (it !== loadedEmoji || sizePx != loadedSize) }?.let { load(it, sizePx) }
    }

    private fun load(
        emoji: CustomEmoji,
        sizePx: Int,
    ) {
        loadedEmoji = emoji
        loadedSize = sizePx
        loading?.cancel()
        picture = pattern.renderer.cachedFrame(emoji, sizePx)
        if (picture != null) {
            invalidateDraw()
        } else {
            loading =
                coroutineScope.launch {
                    picture = pattern.renderer.firstPicture(emoji, sizePx)
                    invalidateDraw()
                }
        }
    }

    private fun reset() {
        loading?.cancel()
        loading = null
        picture = null
        loadedEmoji = null
        loadedSize = 0
    }

    override fun ContentDrawScope.draw() {
        val alpha = pattern.alpha()
        if (alpha > 0f) picture?.let { drawPattern(it, alpha) }
        drawContent()
    }

    private fun DrawScope.drawPattern(
        picture: ImageBitmap,
        alpha: Float,
    ) {
        val filter = filterFor(pattern.color())
        for (slot in SLOTS) {
            val copy = (side * slot[SCALE]).roundToInt()
            val y = (center.y + side * slot[DY] - copy / 2f).roundToInt()
            for (direction in DIRECTIONS) {
                val x = (center.x + direction * side * slot[DX] - copy / 2f).roundToInt()
                drawImage(
                    image = picture,
                    dstOffset = IntOffset(x, y),
                    dstSize = IntSize(copy, copy),
                    alpha = slot[ALPHA] * alpha,
                    colorFilter = filter,
                )
            }
        }
    }

    /** The filter that paints a picture in [color], made again only when the color changes. */
    private fun filterFor(color: Color): ColorFilter? {
        if (color != filterColor) {
            filterColor = color
            filter = repaintFilter(color)
        }
        return filter
    }
}

/**
 * The copies on each side, four values each, in the composable's side: how far the copy's centre is from the
 * composable's centre across and down, its side, and its opacity. Every copy stays clear of the composable and within
 * its height, so nothing above or below it (a header's name and status) ever has the pattern behind it.
 */
private val SLOTS =
    arrayOf(
        floatArrayOf(0.82f, -0.30f, 0.22f, 0.30f),
        floatArrayOf(0.86f, 0.30f, 0.20f, 0.26f),
        floatArrayOf(1.18f, 0.00f, 0.20f, 0.22f),
        floatArrayOf(1.50f, -0.34f, 0.17f, 0.17f),
        floatArrayOf(1.52f, 0.34f, 0.17f, 0.15f),
        floatArrayOf(1.86f, 0.00f, 0.15f, 0.11f),
    )
private const val DX = 0
private const val DY = 1
private const val SCALE = 2
private const val ALPHA = 3

private val OPAQUE = { 1f }

/** The largest copy's side, the size the picture loads at. */
private const val LARGEST_SCALE = 0.22f

/** Towards the start and towards the end. */
private val DIRECTIONS = floatArrayOf(-1f, 1f)
