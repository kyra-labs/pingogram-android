package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints

/** The header's layers: its [tint], with the header's lower corners, then the [bar], which has no color of its own. */
@Composable
internal fun HeaderLayers(
    tint: Color,
    modifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
) {
    val tintShape = MaterialTheme.shapes.extraLarge.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)
    Layout(
        contents = listOf({ if (tint != Color.Transparent) Box(Modifier.clip(tintShape).background(tint)) }, bar),
        modifier = modifier,
    ) { (tints, bars), constraints ->
        val barPlaceable = bars.first().measure(constraints)
        val tintPlaceable =
            tints.firstOrNull()?.measure(Constraints.fixed(barPlaceable.width, barPlaceable.height))
        layout(barPlaceable.width, barPlaceable.height) {
            tintPlaceable?.place(0, 0)
            barPlaceable.place(0, 0)
        }
    }
}
