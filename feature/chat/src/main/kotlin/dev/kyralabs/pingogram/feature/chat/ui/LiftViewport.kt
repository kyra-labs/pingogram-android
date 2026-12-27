package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.IntState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.unit.toSize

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

private class LiftViewportNode(
    private var lift: MessageLiftState,
    private var list: LazyListState,
    private var padding: PaddingValues,
    private var floating: IntState?,
) : Modifier.Node() {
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
        val bottom = with(requireDensity()) { padding.calculateBottomPadding().toPx() }
        return bounds.copy(top = bounds.top + (floating?.intValue ?: 0), bottom = bounds.bottom - bottom)
    }
}
