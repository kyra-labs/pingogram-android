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
 * action's label is its widest. Give each action a `key`, so that a press on one stays its own as others come.
 */
@Composable
internal fun rememberLateActions(actions: List<MessageAction>): (MessageAction) -> Modifier {
    val first = remember { actions.toSet() }
    val growIn = rememberGrowIn()
    return { action -> if (action in first) Modifier else growIn }
}

/** The same for "More", which comes late where the first action to go under it does. */
@Composable
internal fun rememberLateMore(hasMore: Boolean): Modifier {
    val hadMore = remember { hasMore }
    val growIn = rememberGrowIn()
    return if (hadMore) Modifier else growIn
}

@Composable
private fun rememberGrowIn(): Modifier {
    val motionScheme = MaterialTheme.motionScheme
    return remember(motionScheme) {
        Modifier.clipToBounds() then
            GrowInElement(motionScheme.defaultSpatialSpec(), motionScheme.defaultEffectsSpec())
    }
}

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
    /** How much of the action shows, in percent: a spring stops 0.01 before its end, which of a fraction would show. */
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
        // Measured as wide as it ends up, so that its label never wraps on the way, and cut off where the parent is not
        // as wide yet; a parent that did not even give it the width it asks for by now has no more.
        val width = if (constraints.maxWidth < grownTo(own)) constraints.maxWidth else max(constraints.maxWidth, own)
        val item = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, width), maxWidth = width))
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

    private companion object {
        const val WHOLE = 100f
    }
}
