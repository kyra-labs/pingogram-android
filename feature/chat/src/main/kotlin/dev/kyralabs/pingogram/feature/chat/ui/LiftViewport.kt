package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.IntState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.toSize
import kotlin.math.roundToInt

/**
 * Tells [lift] of the [list] of messages that fills this element, and where it shows them in the window: this element
 * without the [floating] pixels its top bars take and what [padding] keeps clear at its bottom, the composer. Asked
 * only as a message is lifted ([MessageLiftState.lift]) and by its menu, never while the list scrolls without one.
 */
internal fun Modifier.liftViewport(
    lift: MessageLiftState,
    list: LazyListState,
    padding: PaddingValues,
    floating: IntState? = null,
): Modifier = this then LiftViewportElement(lift, list, padding, floating)

private data class LiftViewportElement(
    private val lift: MessageLiftState,
    private val list: LazyListState,
    private val padding: PaddingValues,
    private val floating: IntState?,
) : ModifierNodeElement<LiftViewportNode>() {
    override fun create() = LiftViewportNode(lift, list, padding, floating)

    override fun update(node: LiftViewportNode) = node.update(lift, list, padding, floating)
}

/**
 * Asks the list to bring what is inside this element, such as the line a selection's handle was dragged to, clear of
 * the bars over the list ([liftViewport]) and not only inside the list, which runs on under them.
 */
internal fun Modifier.clearOfBars(): Modifier = this then ClearOfBarsElement

private data object ClearOfBarsElement : ModifierNodeElement<ClearOfBarsNode>() {
    override fun create() = ClearOfBarsNode()

    override fun update(node: ClearOfBarsNode) = Unit
}

private class ClearOfBarsNode :
    Modifier.Node(),
    BringIntoViewModifierNode {
    override suspend fun bringIntoView(
        childCoordinates: LayoutCoordinates,
        boundsProvider: () -> Rect?,
    ) {
        val list = findNearestAncestor(LiftViewportKey) as? LiftViewportNode
        val top = list?.coveredTop ?: 0f
        val bottom = list?.coveredBottom ?: 0f
        bringIntoView {
            boundsProvider()?.takeIf { isAttached && childCoordinates.isAttached }?.let {
                val inside = it.translate(requireLayoutCoordinates().localPositionOf(childCoordinates))
                inside.copy(top = inside.top - top, bottom = inside.bottom + bottom)
            }
        }
    }
}

/**
 * How many pixels of [element], [height] high, the bars over the list around this node ([liftViewport]) cover from its
 * top and from its bottom, as far as it reaches under them; none outside such a list.
 */
internal fun DelegatableNode.coveredByBars(
    element: LayoutCoordinates,
    height: Int,
): VerticalCut =
    (findNearestAncestor(LiftViewportKey) as? LiftViewportNode)?.covered(element, height) ?: VerticalCut.None

private object LiftViewportKey

private class LiftViewportNode(
    private var lift: MessageLiftState,
    private var list: LazyListState,
    private var padding: PaddingValues,
    private var floating: IntState?,
) : Modifier.Node(),
    TraversableNode {
    override val traverseKey: Any get() = LiftViewportKey

    /** What the bars over the top of the list cover of it, and what those at its bottom do, in pixels. */
    val coveredTop: Float get() = floating?.intValue?.toFloat() ?: 0f
    val coveredBottom: Float get() = with(requireDensity()) { padding.calculateBottomPadding().toPx() }

    fun covered(
        element: LayoutCoordinates,
        height: Int,
    ): VerticalCut {
        val list = requireLayoutCoordinates()
        val elementTop = list.localPositionOf(element).y
        val top = (coveredTop - elementTop).roundToInt().coerceIn(0, height)
        val below = (elementTop + height - (list.size.height - coveredBottom)).roundToInt()
        return VerticalCut(top, below.coerceIn(0, height - top))
    }

    private val rowAt: (Rect) -> LiftedRow? = { bounds ->
        if (isAttached) {
            LiftedRow(list, bounds, ::windowBounds, listTop = requireLayoutCoordinates().positionInWindow().y)
        } else {
            null
        }
    }

    fun update(
        lift: MessageLiftState,
        list: LazyListState,
        padding: PaddingValues,
        floating: IntState?,
    ) {
        forget()
        this.lift = lift
        this.list = list
        this.padding = padding
        this.floating = floating
        lift.rowAt = rowAt
    }

    override fun onAttach() {
        lift.rowAt = rowAt
    }

    override fun onDetach() = forget()

    private fun forget() {
        if (lift.rowAt === rowAt) lift.rowAt = null
    }

    private fun windowBounds(): Rect? {
        if (!isAttached) return null
        val coordinates = requireLayoutCoordinates()
        val bounds = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
        return bounds.copy(top = bounds.top + coveredTop, bottom = bounds.bottom - coveredBottom)
    }
}
