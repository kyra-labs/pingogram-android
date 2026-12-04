package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.theme.SharedAxisDistance
import dev.kyralabs.pingogram.core.ui.theme.predictiveBackScale

/**
 * Two layers, [cover] drawn over [below] while [state] covers (`docs/adr/0049-chat-list-under-the-conversation.md`):
 * [below] stays composed under it, so going back composes nothing. While the cover fully covers it ([coversFully]),
 * [below] is neither measured nor placed (it keeps its last size) and its own lifecycle is held at CREATED, so its
 * lifecycle-aware collections stop; from the first frame of Back it is placed and started again. While the cover is
 * wanted, no screen reader, focus or touch reaches [below].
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
                        .coverMotion(state, distance, towardsEnd),
                    cover,
                )
            }
        }
    }
}

/**
 * [content] with a lifecycle of its own, its parent's held at CREATED while [state] covers it fully, and laid out only
 * while it does not: then it is neither measured nor placed, and keeps the size it last had.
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
            owner.cap = if (fully) Lifecycle.State.CREATED else Lifecycle.State.RESUMED
        }
    }
    val size = remember { LastSize() }
    // Its measure pass runs while covered but leaves the children alone, so Compose marks them neither measured nor
    // placed and holds back their own requests to lay out again until they are laid out with it.
    Layout(content = { CompositionLocalProvider(LocalLifecycleOwner provides owner, content = content) }) {
        measurables,
        constraints,
        ->
        if (state.coversFully) {
            layout(constraints.constrainWidth(size.width), constraints.constrainHeight(size.height)) {}
        } else {
            val placeables = measurables.map { it.measure(constraints) }
            size.width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
            size.height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
            layout(size.width, size.height) { placeables.forEach { it.place(0, 0) } }
        }
    }
}

/** The layer below's part: shared axis X's outgoing half while the cover comes in or leaves by the button. */
private fun Modifier.belowMotion(
    state: CoveringPanesState,
    distance: Float,
    towardsEnd: Float,
): Modifier =
    graphicsLayer {
        val shift = if (state.leavesByGesture || state.backProgress != null) 0f else state.progress.value
        translationX = -towardsEnd * distance * shift
        alpha = 1f - shift
    }

/**
 * The cover's part: shared axis X's incoming half, or with a back gesture its scale and fade, following the gesture and
 * then leaving from where it was released.
 */
private fun Modifier.coverMotion(
    state: CoveringPanesState,
    distance: Float,
    towardsEnd: Float,
): Modifier =
    graphicsLayer {
        val progress = state.progress.value
        val back = state.backProgress
        if (back != null || state.leavesByGesture) {
            val at = back ?: state.releasedAt
            val scale = predictiveBackScale(at)
            scaleX = scale
            scaleY = scale
            alpha = (1f - at * GESTURE_FADE) * (if (back != null) 1f else progress)
        } else {
            translationX = towardsEnd * distance * (1f - progress)
            alpha = progress
        }
    }

/** The size the covered layer last had, which it keeps while it is not measured; only the layout phase uses it. */
private class LastSize {
    var width = 0
    var height = 0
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

/** How much of its alpha the cover loses over a whole back gesture; the rest goes as it leaves. */
private const val GESTURE_FADE = 0.5f
