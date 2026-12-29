package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.ui.theme.spacing

/** A line of text as a bar in [color], over [fraction] of the width it is given. */
@Composable
internal fun DemoLine(
    fraction: Float,
    color: Color,
) {
    Box(
        Modifier
            .fillMaxWidth(fraction)
            .height(MaterialTheme.spacing.small)
            .background(color, CircleShape),
    )
}
