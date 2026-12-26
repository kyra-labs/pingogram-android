package dev.kyralabs.pingogram.feature.chat.ui.voice

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.util.lerp
import androidx.graphics.shapes.Morph
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.core.ui.transition.snapWhenReducedMotion
import kotlinx.coroutines.flow.collectLatest

/**
 * What the round record button grows into while a finger holds it (`docs/DESIGN_SYSTEM.md` §6 "Composer"): a
 * `Cookie9Sided` of its own color, [rest] wide, that swells with the voice, within a lighter one that swells twice as
 * far, to [loud] at most, which is still clear of the screen's edge. It is drawn behind the button, whose icon,
 * touches and place stay as they are, and past the bar's edges. Its growth and the voice are read in the draw phase.
 */
@Stable
internal class HeldCookie(
    held: Boolean,
    private val rest: Dp,
    private val loud: Dp,
) {
    /** 0 the round button, 1 the cookie. */
    val growth = Animatable(if (held) 1f else 0f)

    /** How far it swells: the voice's level, 0 to 1, on a spring from tick to tick. */
    val loudness = Animatable(0f)

    @OptIn(ExperimentalMaterial3ExpressiveApi::class) // MaterialShapes
    private val morph by lazy(LazyThreadSafetyMode.NONE) { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    private val path = Path()

    /** Draws it in [color] around the center of the button [scope] draws. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class) // toPath
    fun draw(
        scope: DrawScope,
        color: Color,
    ) {
        val grown = growth.value
        if (grown <= 0f) return
        with(scope) {
            val largest = loud.toPx()
            val still = lerp(size.minDimension, rest.toPx(), grown)
            val swell = (largest - rest.toPx()) * loudness.value * grown
            morph.toPath(grown.coerceAtMost(1f), path)
            drawCookie((still + swell).coerceAtMost(largest), color.copy(alpha = HALO_ALPHA))
            drawCookie((still + swell / 2).coerceAtMost(largest), color)
        }
    }

    /** [path], which is one pixel wide, [diameter] wide in the middle. */
    private fun DrawScope.drawCookie(
        diameter: Float,
        color: Color,
    ) = withTransform({
        translate(center.x - diameter / 2, center.y - diameter / 2)
        scale(diameter, diameter, pivot = Offset.Zero)
    }) { drawPath(path, color) }
}

/**
 * The record button's [HeldCookie], grown while [held], swelling with the voice in [meter]. With animations off it is
 * there at once and stays still.
 */
@Composable
internal fun rememberHeldCookie(
    held: Boolean,
    meter: RecordingMeter?,
): HeldCookie {
    val sizes = MaterialTheme.sizes
    val spec by rememberUpdatedState(snapWhenReducedMotion(MaterialTheme.motionScheme.fastSpatialSpec<Float>()))
    val cookie = remember(sizes) { HeldCookie(held, sizes.recordingButton, sizes.recordingButtonLoud) }
    LaunchedEffect(cookie, held) { cookie.growth.animateTo(if (held) 1f else 0f, spec) }
    val voice = meter.takeIf { held && !isReducedMotion() }
    LaunchedEffect(cookie, voice) {
        if (voice == null) {
            cookie.loudness.animateTo(0f, spec)
        } else {
            snapshotFlow { voice.level }.collectLatest { cookie.loudness.animateTo(it, spec) }
        }
    }
    return cookie
}

/** How much of the button's color the lighter cookie around it has. */
private const val HALO_ALPHA = 0.24f
