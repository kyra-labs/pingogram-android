package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.IntState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.unit.toSize

/**
 * Tells [lift] where the list of messages shows them in the window: this element without the [floating] pixels its top
 * bars take and what [padding] keeps clear at its bottom, the composer. Asked only as a message is lifted
 * ([MessageLiftState.lift]), never while the list scrolls.
 */
internal fun Modifier.liftViewport(
    lift: MessageLiftState,
    padding: PaddingValues,
    floating: IntState? = null,
): Modifier = this then LiftViewportElement(lift, padding, floating)

private data class LiftViewportElement(
    private val lift: MessageLiftState,
    private val padding: PaddingValues,
    private val floating: IntState?,
) : ModifierNodeElement<LiftViewportNode>() {
    override fun create() = LiftViewportNode(lift, padding, floating)

    override fun update(node: LiftViewportNode) = node.update(lift, padding, floating)
}

private class LiftViewportNode(
    private var lift: MessageLiftState,
    private var padding: PaddingValues,
    private var floating: IntState?,
) : Modifier.Node() {
    private val viewport: () -> Rect? = ::windowBounds

    fun update(
        lift: MessageLiftState,
        padding: PaddingValues,
        floating: IntState?,
    ) {
        forget()
        this.lift = lift
        this.padding = padding
        this.floating = floating
        lift.viewport = viewport
    }

    override fun onAttach() {
        lift.viewport = viewport
    }

    override fun onDetach() = forget()

    private fun forget() {
        if (lift.viewport === viewport) lift.viewport = null
    }

    private fun windowBounds(): Rect? {
        if (!isAttached) return null
        val coordinates = requireLayoutCoordinates()
        val bounds = Rect(coordinates.positionInWindow(), coordinates.size.toSize())
        val bottom = with(requireDensity()) { padding.calculateBottomPadding().toPx() }
        return bounds.copy(top = bounds.top + (floating?.intValue ?: 0), bottom = bounds.bottom - bottom)
    }
}
