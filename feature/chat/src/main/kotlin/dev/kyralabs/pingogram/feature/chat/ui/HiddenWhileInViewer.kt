package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import dev.kyralabs.pingogram.core.ui.transition.LocalSharedMediaShapes
import dev.kyralabs.pingogram.core.ui.transition.snapWhenReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * This content hidden while the media viewer shows the media of message [messageId] (a bubble's pill over its media,
 * which stays in the bubble while the media flies), and faded back in on the default effects spring once the media
 * has landed; at once with reduced motion. Read in the graphics layer, so it neither composes nor measures anything.
 */
@Composable
internal fun Modifier.hiddenWhileInViewer(messageId: Long): Modifier {
    val shapes = LocalSharedMediaShapes.current ?: return this
    val spec = snapWhenReducedMotion(MaterialTheme.motionScheme.defaultEffectsSpec<Float>())
    val inViewer = remember(shapes, messageId) { { shapes.isInViewer(messageId) } }
    return hiddenWhile(inViewer, spec)
}

/** This content hidden while [hidden], a snapshot read, and faded in on [spec] once it no longer is. */
internal fun Modifier.hiddenWhile(
    hidden: () -> Boolean,
    spec: FiniteAnimationSpec<Float>,
): Modifier = this then HiddenWhileElement(hidden, spec)

private data class HiddenWhileElement(
    val hidden: () -> Boolean,
    val spec: FiniteAnimationSpec<Float>,
) : ModifierNodeElement<HiddenWhileNode>() {
    override fun create() = HiddenWhileNode(hidden, spec)

    override fun update(node: HiddenWhileNode) {
        node.spec = spec
        if (node.hidden !== hidden) {
            node.hidden = hidden
            node.follow()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "hiddenWhile"
    }
}

private class HiddenWhileNode(
    var hidden: () -> Boolean,
    var spec: FiniteAnimationSpec<Float>,
) : Modifier.Node(),
    LayoutModifierNode,
    ObserverModifierNode {
    private val fade = Animatable(1f)
    private var isHidden by mutableStateOf(false)
    private var fading: Job? = null
    private val layer: GraphicsLayerScope.() -> Unit = { alpha = if (isHidden) 0f else fade.value }

    override fun onAttach() {
        // Already hidden when composed while the viewer shows the media: no frame of it drawn first.
        isHidden = observedHidden()
    }

    override fun onObservedReadsChanged() = follow()

    fun follow() {
        val nowHidden = observedHidden()
        if (nowHidden == isHidden) return
        fading?.cancel()
        if (nowHidden) {
            isHidden = true
        } else {
            fading =
                coroutineScope.launch {
                    fade.snapTo(0f)
                    isHidden = false
                    fade.animateTo(1f, spec)
                }
        }
    }

    private fun observedHidden(): Boolean {
        var value = false
        observeReads { value = hidden() }
        return value
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.placeWithLayer(0, 0, layerBlock = layer) }
    }
}
