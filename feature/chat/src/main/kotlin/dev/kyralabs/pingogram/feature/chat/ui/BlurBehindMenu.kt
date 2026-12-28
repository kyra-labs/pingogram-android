package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toIntSize

/**
 * Blurs this opaque content behind the floating message menu by [radius] as far as [lift] shows it (`RenderEffect`,
 * API 31+; below, the scrim alone sets the message off): the blurred content fades in over the sharp one, read in the
 * draw phase. The content is a layer of its own, and so is what fades, so a frame of the fade records neither again.
 */
internal fun Modifier.blurBehindMenu(
    lift: MessageLiftState,
    radius: Dp,
): Modifier = graphicsLayer {}.fadeToBlurred(lift, radius).graphicsLayer {}

/**
 * Draws the content, and over it, as opaque as the menu of [lift] shows, the same blurred by [radius]: once that covers
 * it, alone. The blurred one is recorded and blurred once, when the menu opens, as neither its radius nor what it
 * records changes: the changes inside the content's own layer reach it by themselves.
 */
internal fun Modifier.fadeToBlurred(
    lift: MessageLiftState,
    radius: Dp,
): Modifier = this then FadeToBlurredElement(lift, radius)

private data class FadeToBlurredElement(
    private val lift: MessageLiftState,
    private val radius: Dp,
) : ModifierNodeElement<FadeToBlurredNode>() {
    override fun create() = FadeToBlurredNode(lift, radius)

    override fun update(node: FadeToBlurredNode) {
        node.lift = lift
        node.radius = radius
    }
}

private class FadeToBlurredNode(
    var lift: MessageLiftState,
    var radius: Dp,
) : Modifier.Node(),
    DrawModifierNode {
    /** The blurred content; null while the menu is closed. */
    private var blurred: GraphicsLayer? = null

    /** The blur by [blurPx], kept between openings. */
    private var blur: BlurEffect? = null
    private var blurPx = 0f

    override fun ContentDrawScope.draw() {
        val shown = lift.visibility
        if (shown > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (shown < 1f) drawContent()
            val layer = blurredContent()
            layer.alpha = shown
            drawLayer(layer)
        } else {
            release()
            drawContent()
        }
    }

    /** The blurred content, recorded only when it is new or has another size. */
    private fun ContentDrawScope.blurredContent(): GraphicsLayer {
        val content = this
        val layer = blurred ?: requireGraphicsContext().createGraphicsLayer().also { blurred = it }
        val px = radius.toPx()
        if (blur == null || blurPx != px) {
            blur = BlurEffect(px, px, TileMode.Clamp)
            blurPx = px
        }
        layer.renderEffect = blur
        layer.clip = true
        if (layer.size != size.toIntSize()) layer.record { content.drawContent() }
        return layer
    }

    override fun onDetach() = release()

    private fun release() {
        blurred?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        blurred = null
    }
}
