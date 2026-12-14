package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints

/**
 * Traces each measure of what this modifies as section [name] ([OpenChatTrace.section]): a lazy list composes the
 * items it brings in as it is measured, so the section holds their composition. It measures and places as if it were
 * not there; before Android 10, where no section is written, it is not there.
 */
fun Modifier.tracedMeasure(name: String): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) this then TracedMeasureElement(name) else this

private data class TracedMeasureElement(
    val name: String,
) : ModifierNodeElement<TracedMeasureNode>() {
    override fun create() = TracedMeasureNode(name)

    override fun update(node: TracedMeasureNode) {
        node.name = name
    }
}

private class TracedMeasureNode(
    var name: String,
) : Modifier.Node(),
    LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = OpenChatTrace.section(name) { measurable.measure(constraints) }
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}
