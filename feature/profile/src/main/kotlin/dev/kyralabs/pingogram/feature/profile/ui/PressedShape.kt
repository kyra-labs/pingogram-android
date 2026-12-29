package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion

/**
 * The shape of a profile picture that opens in full screen (`docs/DESIGN_SYSTEM.md` §5.1): its corners go from [rest]
 * to [pressed] while [interactions] has a press, and back, on the scheme's fast spatial spring; never with reduced
 * motion. They are read as the shape is drawn or a flight leaves, so nothing is composed on the way.
 */
@Composable
internal fun rememberPressedShape(
    interactions: InteractionSource,
    rest: CornerBasedShape,
    pressed: CornerBasedShape,
): PressedShape {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val isPressed by interactions.collectIsPressedAsState()
    val target = if (isPressed && !isReducedMotion()) 1f else 0f
    LaunchedEffect(target, spec) { progress.animateTo(target, spec) }
    return remember(rest, pressed) { PressedShape(rest, pressed) { progress.value } }
}

/** [corners] between a picture's own and its pressed ones, as far as [progress] says ([rememberPressedShape]). */
internal class PressedShape(
    rest: CornerBasedShape,
    pressed: CornerBasedShape,
    private val progress: () -> Float,
) {
    val corners: CornerBasedShape =
        RoundedCornerShape(
            topStart = between(rest.topStart, pressed.topStart),
            topEnd = between(rest.topEnd, pressed.topEnd),
            bottomEnd = between(rest.bottomEnd, pressed.bottomEnd),
            bottomStart = between(rest.bottomStart, pressed.bottomStart),
        )

    private fun between(
        rest: CornerSize,
        pressed: CornerSize,
    ) = object : CornerSize {
        override fun toPx(
            shapeSize: Size,
            density: Density,
        ) = lerp(rest.toPx(shapeSize, density), pressed.toPx(shapeSize, density), progress())
    }

    /**
     * [shape] at rest, with the same corners as this one there, and [corners] from the first moment of a press; nothing
     * but the bounds while [isPulled], as the corners differ then (`Modifier.clipCorners`).
     */
    fun over(
        shape: Shape,
        isPulled: () -> Boolean = { false },
    ): Shape =
        object : Shape {
            override fun createOutline(
                size: Size,
                layoutDirection: LayoutDirection,
                density: Density,
            ): Outline {
                val cut =
                    when {
                        isPulled() -> RectangleShape
                        progress() > 0f -> corners
                        else -> shape
                    }
                return cut.createOutline(size, layoutDirection, density)
            }
        }
}
