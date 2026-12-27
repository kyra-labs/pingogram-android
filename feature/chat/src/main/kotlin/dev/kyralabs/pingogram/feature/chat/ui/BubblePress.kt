package dev.kyralabs.pingogram.feature.chat.ui

import android.view.ViewConfiguration
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import dev.kyralabs.pingogram.core.ui.theme.PRESSED_STATE_LAYER_OPACITY
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * How strongly a message's bubble shows that it is pressed ([strength], 0 to 1, read in the draw phase only), moving
 * on [spec]. The copy the menu lifts takes it over from the bubble ([PressedRow.press]), so it fades there too.
 */
@Stable
internal class BubblePress(
    private val spec: FiniteAnimationSpec<Float>,
) {
    var strength by mutableFloatStateOf(0f)
        private set

    private var motion: Job? = null

    /** A finger is down: the bubble shows it once it has stayed as long as Android's own controls wait in a list. */
    fun down(scope: CoroutineScope) {
        val before = motion
        motion =
            scope.launch {
                before?.cancelAndJoin()
                delay(ViewConfiguration.getTapTimeout().toLong())
                moveTo(1f)
            }
    }

    /**
     * The finger is up or moved away; a tap ([tapped]) quicker than the wait shows whole before it fades. With
     * animations off the fade takes no time: the press of a tap that [waits] for a second one stays as long as that.
     */
    fun up(
        scope: CoroutineScope,
        tapped: Boolean,
        waits: Boolean,
    ) {
        val before = motion
        motion =
            scope.launch {
                before?.cancelAndJoin()
                if (tapped) {
                    moveTo(1f)
                    val still = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
                    if (waits && still) delay(ViewConfiguration.getDoubleTapTimeout().toLong())
                }
                moveTo(0f)
            }
    }

    /** The bubble left its list: nothing stays pressed in the copy. */
    fun clear() {
        strength = 0f
    }

    private suspend fun moveTo(target: Float) {
        if (strength != target) animate(strength, target, animationSpec = spec) { value, _ -> strength = value }
    }
}

/** The state layer of a pressed bubble: [color], its content's, at Material's opacity in the bubble's [shape]. */
internal fun Modifier.pressLayer(
    press: BubblePress?,
    shape: Shape,
    color: Color,
): Modifier =
    if (press == null) {
        this
    } else {
        drawWithContent {
            drawContent()
            val strength = press.strength
            if (strength > 0f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(outline, color, alpha = strength * PRESSED_STATE_LAYER_OPACITY)
            }
        }
    }
