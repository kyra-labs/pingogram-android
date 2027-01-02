package dev.kyralabs.pingogram.feature.calls.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.component.Avatar
import dev.kyralabs.pingogram.core.ui.theme.rememberMorphShape
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import dev.kyralabs.pingogram.feature.calls.R
import kotlinx.coroutines.delay
import kotlin.coroutines.coroutineContext

/**
 * The avatar clipped to a cookie (`docs/DESIGN_SYSTEM.md` §4): [MaterialShapes.Cookie9Sided] while the call rings,
 * turning a lobe at a time on the default spatial spring with the photo kept upright, morphing to the calmer
 * [MaterialShapes.Cookie12Sided] once it is answered. An incoming call shows it at [size]; otherwise it shrinks to
 * [IN_CALL_SCALE] of it, in its graphics layer, so nothing is measured again. Still with reduced motion.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CallAvatar(
    person: CallPerson,
    size: Dp,
    ringing: Boolean,
    large: Boolean,
) {
    val shape = rememberMorphShape(MaterialShapes.Cookie12Sided, MaterialShapes.Cookie9Sided, morphed = ringing)
    val turn = rememberRingTurn(ringing)
    val scale = animateFloatAsState(if (large) 1f else IN_CALL_SCALE, MaterialTheme.motionScheme.defaultSpatialSpec())
    val name = person.name.ifBlank { stringResource(R.string.call_someone) }
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = turn()
            }.clip(shape),
    ) {
        Avatar(
            photo = person.photo,
            name = name,
            id = person.userId,
            size = size,
            modifier = Modifier.graphicsLayer { rotationZ = -turn() },
            account = LocalCallPictureAccount.current,
        )
    }
}

/**
 * The avatar's angle while [ringing]: a ninth of a turn (one lobe of the cookie) every [RING_TURN_MILLIS], read in the
 * draw phase. It stays where it is once the call is answered, at 0 with reduced motion or power saving
 * ([LocalStillCallAnimations]), and where infinite animations are off (UI tests).
 */
@Composable
private fun rememberRingTurn(ringing: Boolean): () -> Float {
    val rotation = remember { Animatable(0f) }
    val animate = ringing && !isReducedMotion() && !LocalStillCallAnimations.current
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(animate, spec) {
        if (!animate) return@LaunchedEffect
        val turn: suspend () -> Unit = {
            while (true) {
                delay(RING_TURN_MILLIS)
                // Kept within a turn, so the angle never grows without bound.
                rotation.snapTo(rotation.value % FULL_TURN)
                rotation.animateTo(rotation.value + FULL_TURN / RING_LOBES, spec)
            }
        }
        val policy = coroutineContext[InfiniteAnimationPolicy]
        if (policy != null) policy.onInfiniteOperation(turn) else turn()
    }
    return remember(rotation) { { rotation.value } }
}

/** The avatar during a call and while calling, against an incoming call's. */
private const val IN_CALL_SCALE = 0.72f

/** How long the avatar rests between its turns while ringing; the spring of a turn takes about half of it. */
private const val RING_TURN_MILLIS = 1_200L

/** The lobes of the ringing cookie ([MaterialShapes.Cookie9Sided]): each turn moves one lobe on. */
private const val RING_LOBES = 9

private const val FULL_TURN = 360f
