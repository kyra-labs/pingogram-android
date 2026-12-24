package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize

/**
 * The size content of a container transform has at rest, from the transform's lookahead, and whether it is held at it
 * ([neverBelow]). A spring that shrinks the bounds from a whole screen to a small button swings past the button's size,
 * by 1.5% of its way on the default spatial spring: 12 dp of the 32 dp of a chip on a tall phone. Written in the layout
 * phase, read there and in the draw phase after it.
 */
internal class RestingSize {
    var size: IntSize = IntSize.Zero

    /** The moving bounds are down to [size], or below it: the content keeps its size, whatever they are. */
    var isHeld: Boolean = false
}

/**
 * Measures the content to the moving bounds, but never below its [resting] size, centred where they are smaller.
 * Bounds a pixel larger count as that size too: the spring's second swing is 1.5% of its first, which on a tall phone
 * rounds to a pixel, and would show as a last twitch. This modifier itself for content that keeps none.
 */
internal fun Modifier.neverBelow(resting: RestingSize?): Modifier {
    if (resting == null) return this
    return layout { measurable, constraints ->
        // Shared bounds give their content exactly their own size while they move, and its own constraints otherwise.
        val moving = !isLookingAhead && constraints.hasFixedWidth && constraints.hasFixedHeight
        if (!moving) {
            val placeable = measurable.measure(constraints)
            if (isLookingAhead) resting.size = IntSize(placeable.width, placeable.height) else resting.isHeld = false
            return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val keepsWidth = width <= resting.size.width + 1
        val keepsHeight = height <= resting.size.height + 1
        resting.isHeld = keepsWidth || keepsHeight
        val placeable =
            measurable.measure(
                Constraints.fixed(
                    if (keepsWidth) resting.size.width else width,
                    if (keepsHeight) resting.size.height else height,
                ),
            )
        layout(width, height) {
            placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2)
        }
    }
}
