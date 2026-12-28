package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round

/** Where the bar has one of the [HeaderParts] at rest, from its left and up from its bottom edge, and how it fits. */
internal class RestingPlace {
    var coordinates: LayoutCoordinates? = null
    var constraints = Constraints()

    var left = 0
        private set
    var fromBottom = 0
        private set
    var size = IntSize.Zero
        private set

    /** Notes the part's place in [bar]; false where the bar has none. */
    fun measure(bar: LayoutCoordinates): Boolean {
        val part = coordinates?.takeIf { it.isAttached } ?: return false
        val at = bar.localPositionOf(part, Offset.Zero).round()
        left = at.x
        fromBottom = at.y - bar.size.height
        size = part.size
        return true
    }
}

/** [content] in the bar, at rest at [place]; while the header is pulled ([isLifted]) only the room it took there. */
@Composable
internal fun Resting(
    place: RestingPlace,
    isLifted: Boolean,
    content: @Composable () -> Unit,
) {
    if (isLifted) {
        Spacer(Modifier.layout { _, _ -> layout(place.size.width, place.size.height) {} })
    } else {
        Box(
            Modifier
                .onPlaced { place.coordinates = it }
                .layout { measurable, constraints ->
                    place.constraints = constraints
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                },
        ) { content() }
    }
}
