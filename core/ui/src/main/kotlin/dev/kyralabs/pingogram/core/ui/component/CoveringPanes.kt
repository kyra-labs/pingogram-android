package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.theme.MOTION_REST_THRESHOLD_PX
import dev.kyralabs.pingogram.core.ui.theme.SharedAxisDistance
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackShift
import dev.kyralabs.pingogram.core.ui.trace.CloseChatTrace
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused

/**
 * Two layers, [cover] drawn over [below] while [state] covers (`docs/adr/0049-chat-list-under-the-conversation.md`):
 * [below] stays composed under it, so going back composes nothing. While the cover fully covers it ([coversFully]),
 * [below] stays laid out with its drawing recorded, under a layer at alpha 0 that is never drawn, its own lifecycle is
 * held at CREATED, so its lifecycle-aware collections stop, and its endless animations hold still; from the first
 * frame of Back it is started again and only its layer's alpha changes. While the cover is wanted, no screen reader,
 * focus or touch reaches [below].
 *
 * The cover comes in on the shared axis X, [below] doing the outgoing half; Back by the button plays it in reverse,
 * and a back gesture scales the cover with the gesture over [below], which stays as it is. All of it in graphics
 * layers, read in the draw phase: no frame of it composes.
 *
 * A cover that has gone out stays composed, stopped and neither laid out nor drawn ([CoverLayer]); its composition,
 * and the view models it holds, are disposed of in a later frame, once no finger, scroll or fling moves [below]
 * ([tearDownOnceStill]), so the frame that ends the way out does not also do that. Covered again before then, a new
 * cover replaces it.
 */
@Composable
fun CoveringPanes(
    state: CoveringPanesState,
    below: @Composable () -> Unit,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val distance = with(LocalDensity.current) { SharedAxisDistance.toPx() }
    val towardsEnd = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    // Focus in the layer below leaves it as the cover comes, and any that enters it while covered (its own request)
    // leaves at once; focus elsewhere (the cover's own) is left alone.
    val focusManager = LocalFocusManager.current
    val belowFocus = remember { HeldFocus() }
    LaunchedEffect(state.isCovering) {
        if (state.isCovering && belowFocus.has) focusManager.clearFocus(force = true)
    }
    val stillness = remember { Stillness() }
    val corner = MaterialTheme.shapes.extraLarge.topStart
    LaunchedEffect(state, stillness) { tearDownOnceStill(state, stillness) }
    Box(modifier.watchTouches(stillness)) {
        CoveredLayer(state) {
            Box(
                Modifier
                    .onFocusChanged {
                        belowFocus.has = it.hasFocus
                        if (it.hasFocus && state.isCovering) focusManager.clearFocus(force = true)
                    }.then(if (state.isCovering) Covered else Modifier)
                    .belowMotion(state, distance, towardsEnd)
                    .nestedScroll(stillness),
            ) { below() }
        }
        if (state.coverShown) {
            key(state.generation) {
                CoverLayer(
                    state,
                    Modifier
                        .then(if (state.isCovering) TakesTouches else Modifier)
                        .coverMotion(state, distance, towardsEnd, corner),
                    cover,
                )
            }
        }
    }
}

/**
 * [content] with a lifecycle of its own, its parent's held at CREATED while [state] covers it fully, and its endless
 * animations held still then, on the cover's way in, and on its way out by the button
 * ([CoveringPanesState.holdsBelow]). It stays laid out under the cover, so its recorded drawing is kept and Back's
 * first frame lays out and records none of it again; only its layer's alpha changes ([belowMotion]), and nothing in it
 * renders that layer again until the way out ends.
 */
@Composable
private fun CoveredLayer(
    state: CoveringPanesState,
    content: @Composable () -> Unit,
) {
    val parent = LocalLifecycleOwner.current
    // Held from the start when it starts covered (restored), so its collections never start.
    val owner =
        remember(parent) {
            CappedLifecycleOwner(parent).apply {
                cap = if (state.coversFully) Lifecycle.State.CREATED else Lifecycle.State.RESUMED
            }
        }
    DisposableEffect(owner) {
        owner.attach()
        onDispose { owner.detach() }
    }
    LaunchedEffect(owner, state) {
        snapshotFlow { state.coversFully }.collect { fully ->
            when {
                fully -> {
                    owner.cap = Lifecycle.State.CREATED
                }

                owner.cap != Lifecycle.State.RESUMED -> {
                    TeardownTrace.section(CloseChatTrace.LIST_RESUME) { owner.cap = Lifecycle.State.RESUMED }
                }
            }
        }
    }
    // Under an alpha of 0 its layer is never drawn, but anything that changes in it is recorded again: what animates
    // for ever would be recorded for every frame under the cover, and render its layer again in each frame it fades in.
    val outer = LocalAnimationsPaused.current
    val paused = remember(state, outer) { { state.holdsBelow || outer() } }
    Layout(
        content = {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalAnimationsPaused provides paused,
                content = content,
            )
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
        val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
        layout(width, height) { placeables.forEach { it.place(0, 0) } }
    }
}

/** The layer below's part: shared axis X's outgoing half while the cover comes in or leaves by the button. */
private fun Modifier.belowMotion(
    state: CoveringPanesState,
    distance: Float,
    towardsEnd: Float,
): Modifier =
    graphicsLayer {
        val shift = state.belowShift()
        translationX = -towardsEnd * distance * shift
        alpha = 1f - shift
    }

/** How far the layer below has gone out with the cover (0 to 1): its alpha is 1 less this. Read in the draw phase. */
internal fun CoveringPanesState.belowShift(): Float =
    when {
        leavesByGesture || backProgress != null -> 0f
        else -> progress.value
    }

/**
 * The cover's part: shared axis X's incoming half, or with a back gesture its scale, opaque while the gesture is held,
 * following the gesture and then leaving from where it was released. Its corners round to [corner] in step with the
 * scale.
 */
private fun Modifier.coverMotion(
    state: CoveringPanesState,
    distance: Float,
    towardsEnd: Float,
    corner: CornerSize,
): Modifier =
    graphicsLayer {
        val back = state.backProgress
        if (back != null || state.leavesByGesture) {
            val scale = predictiveBackScale(back ?: state.releasedAt)
            scaleX = scale
            scaleY = scale
            val radius = predictiveBackShift(scale, corner.toPx(size, this))
            if (radius > MOTION_REST_THRESHOLD_PX) {
                shape = RoundedCornerShape(radius)
                clip = true
            }
        } else {
            translationX = towardsEnd * distance * (1f - state.progress.value)
        }
        alpha = state.coverAlpha()
    }

/**
 * The cover's alpha, read in the draw phase. From Back by the button it stays under [LEAVING_ALPHA], so Back's first
 * frame, which draws the cover anyway, draws it into its layer, and the next one, which draws the layer below's for the
 * first time, only places it: the two first renders never share a frame.
 */
internal fun CoveringPanesState.coverAlpha(): Float {
    val progress = progress.value
    val back = backProgress
    return when {
        // Opaque while the gesture is held, so the list below shows around the cover rather than through it (§5).
        back != null -> 1f

        leavesByGesture -> progress

        isCovering -> progress

        else -> minOf(progress, LEAVING_ALPHA)
    }
}

/**
 * Takes every touch on the cover, so none reaches the layer below while the cover is wanted: the cover is the sibling
 * on top, and a touch goes to the topmost sibling it hits only. It does not consume them. Its pass runs after the
 * cover's content has seen each change, and the content's gesture detectors look again in the final pass: a scroll
 * whose first moves stay under touch slop, or a tap that moves a little, would find them consumed and stop.
 */
private val TakesTouches =
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent()
        }
    }

/** Under 1, so the cover has a layer of its own, by less than half of a colour step of 8 bits: nothing shows it. */
internal const val LEAVING_ALPHA = 1f - 1f / 512
