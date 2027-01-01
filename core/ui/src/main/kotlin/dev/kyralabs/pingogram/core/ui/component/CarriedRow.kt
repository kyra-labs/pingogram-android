package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.gesture.SettlingOffset
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Shows row [id] of [state], whose rows are carried ([rememberRowCarry]), as `docs/DESIGN_SYSTEM.md` §5 "Carried
 * rows" says: pressed it gives a little, in the hand it grows and follows the finger above the other rows, and those
 * move away from the gap, the ones right beside it with rounder corners there. [interactions] is its list item's
 * source: from it comes the press, while the row may be moved ([enabled]), and it hears that the row is dragged, so
 * that the list item takes Material's dragged shape, elevation and color by itself; [CarriedRowRipple] around it keeps
 * it without a state layer meanwhile. [insets] are those of the list item in the row.
 *
 * All this is read in the layout and draw phases, and a row at rest has no layer and nothing that animates.
 */
@Composable
fun <K : Any> Modifier.carriedRow(
    state: ListReorderState<K>,
    id: K,
    interactions: MutableInteractionSource,
    insets: PaddingValues,
    enabled: Boolean = true,
): Modifier {
    val carried = state as? CarriedReorderState<K> ?: return this
    val shapes = MaterialTheme.shapes
    return this then
        CarriedRowElement(carried, id, interactions, enabled, GapCorners(shapes.extraSmall, shapes.large, insets))
}

private data class CarriedRowElement<K : Any>(
    val state: CarriedReorderState<K>,
    val id: K,
    val interactions: MutableInteractionSource,
    val enabled: Boolean,
    val corners: GapCorners,
) : ModifierNodeElement<CarriedRowNode<K>>() {
    val key get() = state.rowKey(id)
    val isDragged get() = id == state.draggedId

    override fun create() = CarriedRowNode(this)

    override fun update(node: CarriedRowNode<K>) = node.show(this)
}

private class CarriedRowNode<K : Any>(
    private var row: CarriedRowElement<K>,
) : Modifier.Node(),
    LayoutModifierNode,
    ObserverModifierNode {
    /** How far the row gives under the finger, from 0 to 1; only while it does. */
    private var press: SettlingOffset? by mutableStateOf(null)
    private var listening: Job? = null

    /** What the list item heard of the row in the hand. */
    private var drag: DragInteraction.Start? = null
    private val open = OpenInteractions()

    private val layer: GraphicsLayerScope.() -> Unit = {
        val carry = row.state.carry
        val scale = scaleOf(carry.liftOf(row.key), press?.value ?: 0f)
        scaleX = scale
        scaleY = scale
        translationX = if (row.isDragged) carry.sideways.value else 0f
        translationY = carry.shiftOf(row.key) + if (row.isDragged) row.state.offset else 0f
        val gap = carry.gapAt(row.key)
        clip = gap != 0f
        shape = if (gap != 0f) GapShape(row.corners, gap) else RectangleShape
    }

    fun show(row: CarriedRowElement<K>) {
        if (row.interactions != this.row.interactions) forget()
        this.row = row
        if (isAttached) watch()
    }

    override fun onAttach() = watch()

    override fun onDetach() = forget()

    /** Nothing more comes from the list item, and it hears that the row is not in the hand anymore. */
    private fun forget() {
        press = null
        drag?.let { row.interactions.tryEmit(DragInteraction.Stop(it)) }
        drag = null
        listening?.cancel()
        listening = null
        open.clear()
    }

    private fun watch() {
        listening = listening ?: coroutineScope.launch { row.interactions.interactions.collect { hear(it) } }
        onObservedReadsChanged()
    }

    private fun hear(interaction: Interaction) {
        open.hear(interaction, isHeld = drag != null)
        when (interaction) {
            is PressInteraction.Press -> if (row.enabled) press(to = 1f)
            is PressInteraction.Release, is PressInteraction.Cancel -> press(to = 0f)
        }
    }

    private fun press(to: Float) {
        val carry = row.state.carry
        if (carry.isStill) return
        val press = press ?: if (to > 0f) SettlingOffset().also { press = it } else return
        press.settle(coroutineScope, to, carry.liftSpec) { if (to == 0f) this.press = null }
    }

    override fun onObservedReadsChanged() {
        var isHeld = false
        observeReads { isHeld = row.state.carry.held == row.key }
        val started = drag
        if (isHeld && started == null) {
            drag = DragInteraction.Start().also(row.interactions::tryEmit)
            // The finger still presses the list item, but the row grows now.
            press(to = 0f)
        } else if (!isHeld && started != null) {
            row.interactions.tryEmit(DragInteraction.Stop(started))
            drag = null
            coroutineScope.launch {
                // The ripple comes back as the row composes, and listens from the frame after.
                repeat(2) { withFrameNanos { } }
                open.tellAgain(row.interactions)
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            if (press != null || row.isDragged || row.state.carry.isMoving(row.key)) {
                placeable.placeWithLayer(0, 0, zIndex = if (row.isDragged) 1f else 0f, layerBlock = layer)
            } else {
                placeable.place(0, 0)
            }
        }
    }
}

/** A row's size, lifted as far as [lift] says and given way under the finger as far as [press] does, each to 1. */
private fun scaleOf(
    lift: Float,
    press: Float,
): Float = 1f + (RowCarryTokens.LIFTED_SCALE - 1f) * lift - (1f - RowCarryTokens.PRESSED_SCALE) * press

/** The corners of a row in a group: [resting] inside the group, [opened] beside the gap, on a container [insets] in. */
private data class GapCorners(
    val resting: CornerBasedShape,
    val opened: CornerBasedShape,
    val insets: PaddingValues,
)

/** Cuts a row's corners beside the gap, as far as it opened ([RowCarry.gapAt]); the others stay as the row has them. */
private class GapShape(
    private val corners: GapCorners,
    private val gap: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline =
        with(density) {
            val insets = corners.insets
            val container =
                Rect(
                    left = insets.calculateLeftPadding(layoutDirection).toPx(),
                    top = insets.calculateTopPadding().toPx(),
                    right = size.width - insets.calculateRightPadding(layoutDirection).toPx(),
                    bottom = size.height - insets.calculateBottomPadding().toPx(),
                )
            val resting = corners.resting.topStart.toPx(container.size, density)
            val opened = corners.opened.topStart.toPx(container.size, density)
            val radius = CornerRadius(lerp(resting, opened, abs(gap)))
            val top = if (gap > 0f) radius else CornerRadius.Zero
            val bottom = if (gap < 0f) radius else CornerRadius.Zero
            Outline.Rounded(RoundRect(container, top, top, bottom, bottom))
        }
}
