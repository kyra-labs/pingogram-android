package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * How the actions that join a message's open menu late come in (`docs/DESIGN_SYSTEM.md` §6 "Message actions"): one that
 * was not among those it opened with grows from nothing to its height on the motion scheme's default spatial spring,
 * fading in on its default effects spring, and what is below it moves along; so does the menu's width where the
 * action's label is its widest. Give each action a `key`, so that a press on one stays its own as others come. "More"
 * ([MoreState]) comes in like them, late where the first action to go under it is.
 */
@Composable
internal fun <T> rememberLateActions(actions: List<T>): (T) -> Modifier {
    val motionScheme = MaterialTheme.motionScheme
    val first = remember { actions.toSet() }
    val growIn =
        remember(motionScheme) {
            Modifier.clipToBounds() then
                GrowInElement(motionScheme.defaultSpatialSpec(), motionScheme.defaultEffectsSpec())
        }
    return { action -> if (action in first) Modifier else growIn }
}

/**
 * Has a menu get as wide as the actions here need along with [grown], how much of them shows in percent, rather than
 * at once: they unfold in it ([UnderMore]), which is [closed] pixels wide without them.
 */
internal fun Modifier.widensMenu(
    closed: Int,
    grown: () -> Float,
): Modifier = this then WidenElement(closed, grown)

/**
 * These constraints for actions that ask for a width of [own] and by now for [soFar] of it: as wide as they end up, so
 * that no label wraps on the way, and cut off where the menu is not as wide yet; a menu that did not even give them
 * [soFar] has no more.
 */
private fun Constraints.asWideAs(
    own: Int,
    soFar: Int,
): Constraints {
    val width = if (maxWidth < soFar) maxWidth else max(maxWidth, own)
    return copy(minWidth = minOf(minWidth, width), maxWidth = width)
}

private data class WidenElement(
    private val closed: Int,
    private val grown: () -> Float,
) : ModifierNodeElement<WidenNode>() {
    override fun create() = WidenNode(closed, grown)

    override fun update(node: WidenNode) {
        node.closed = closed
        node.grown = grown
    }
}

private class WidenNode(
    var closed: Int,
    var grown: () -> Float,
) : Modifier.Node(),
    LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val own = measurable.maxIntrinsicWidth(Constraints.Infinity)
        val actions = measurable.measure(constraints.asWideAs(own, soFar = widthOf(own)))
        return layout(constraints.constrainWidth(actions.width), actions.height) { actions.placeRelative(0, 0) }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = widthOf(measurable.maxIntrinsicWidth(height))

    /** From the closed menu's width to their [own], where that is more. */
    private fun widthOf(own: Int): Int =
        if (own <= closed) own else closed + ((own - closed) * grown() / WHOLE).roundToInt()
}

/** All of an action, in percent: a spring stops 0.01 before its end, which of a fraction would show. */
internal const val WHOLE = 100f

private data class GrowInElement(
    private val size: FiniteAnimationSpec<Float>,
    private val fade: FiniteAnimationSpec<Float>,
) : ModifierNodeElement<GrowInNode>() {
    override fun create() = GrowInNode(size, fade)

    override fun update(node: GrowInNode) = Unit
}

private class GrowInNode(
    private val size: FiniteAnimationSpec<Float>,
    private val fade: FiniteAnimationSpec<Float>,
) : Modifier.Node(),
    LayoutModifierNode {
    /** How much of the action shows, of [WHOLE]. */
    private val grown = Animatable(0f)
    private val opacity = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch { grown.animateTo(WHOLE, size) }
        coroutineScope.launch { opacity.animateTo(1f, fade) }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val own = measurable.maxIntrinsicWidth(Constraints.Infinity)
        val item = measurable.measure(constraints.asWideAs(own, soFar = grownTo(own)))
        val height = grownTo(item.height)
        return layout(constraints.constrainWidth(item.width), height) {
            item.placeRelativeWithLayer(0, height - item.height) { alpha = opacity.value }
        }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int {
        // As wide as the whole action asks for: at the [height] that shows of it so far, it would ask for less.
        return grownTo(measurable.maxIntrinsicWidth(Constraints.Infinity))
    }

    private fun grownTo(length: Int): Int = (length * grown.value / WHOLE).roundToInt()
}
