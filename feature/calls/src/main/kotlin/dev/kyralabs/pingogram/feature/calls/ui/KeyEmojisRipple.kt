package dev.kyralabs.pingogram.feature.calls.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlin.math.hypot

/** The call key's emojis: [large] to compare them. */
@Composable
internal fun keyEmojisStyle(large: Boolean): TextStyle =
    if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge

/**
 * How far the ripple of [KeyEmojis]' pill reaches: from the middle of the small pill to the far corner of the large
 * one, for the emojis of [key].
 *
 * Android sets a ripple's radius, and since Android 12 its middle too, as the press starts and keeps them, while the
 * tap makes the pill larger: a radius taken from the pill under the finger, as Compose does by itself, ended short of
 * its ends. The same for the large pill, which it covers too: another radius makes another ripple, and the one that
 * runs would end.
 */
@Composable
internal fun keyEmojisRippleRadius(key: String): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val small = keyEmojisStyle(large = false)
    val large = keyEmojisStyle(large = true)
    val spacing = MaterialTheme.spacing
    val icon = MaterialTheme.sizes.inlineIcon
    return remember(key, measurer, density, small, large) {
        fun pill(style: TextStyle): DpSize {
            val measured = measurer.measure(key, style).size
            val text = with(density) { DpSize(measured.width.toDp(), measured.height.toDp()) }
            return DpSize(
                width = spacing.medium * 2 + icon + spacing.small + text.width,
                height = spacing.small * 2 + maxOf(icon, text.height),
            )
        }
        val pressed = pill(small)
        val grown = pill(large)
        hypot((grown.width - pressed.width / 2).value, (grown.height - pressed.height / 2).value).dp
    }
}
