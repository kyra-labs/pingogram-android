package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.kyralabs.pingogram.core.ui.navigation.Covered
import dev.kyralabs.pingogram.core.ui.transition.LocalAnimationsPaused
import kotlinx.coroutines.flow.collectLatest

/**
 * [CoveringPanes]' cover, with what ends its way out. In the frame that ends it, its lifecycle stops at CREATED, so
 * what must end at once ends as its disposal ended it (what plays, a recording), and its focus goes. From then on it
 * is neither measured nor placed, so nothing draws, touches or reads it out, and its endless animations hold still
 * ([LocalAnimationsPaused]), until [tearDownLater] disposes of it; view models it holds are cleared only then.
 */
@Composable
internal fun CoverLayer(
    state: CoveringPanesState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val parent = LocalLifecycleOwner.current
    val owner = remember(parent) { CappedLifecycleOwner(parent) }
    DisposableEffect(owner) {
        owner.attach()
        onDispose { owner.detach() }
    }
    val focusManager = LocalFocusManager.current
    val focus = remember { HeldFocus() }
    val left = state.hasLeft
    if (left) {
        DisposableEffect(owner) {
            if (focus.has) focusManager.clearFocus(force = true)
            owner.cap = Lifecycle.State.CREATED
            onDispose {}
        }
    }
    val outer = LocalAnimationsPaused.current
    val paused = remember(state, outer) { { state.hasLeft || outer() } }
    Box(
        modifier
            .layout { measurable, constraints ->
                if (state.hasLeft) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
            }.onFocusChanged { focus.has = it.hasFocus }
            .then(if (left) Covered else Modifier),
    ) {
        CompositionLocalProvider(
            LocalLifecycleOwner provides owner,
            LocalAnimationsPaused provides paused,
            content = content,
        )
    }
}

/**
 * Disposes of a cover that has left ([CoveringPanesState.hasLeft]) two frames after the one that ended its way out, so
 * that frame does not also dispose of it.
 */
internal suspend fun tearDownLater(state: CoveringPanesState) {
    snapshotFlow { state.hasLeft }.collectLatest { left ->
        if (!left) return@collectLatest
        withFrameNanos { }
        withFrameNanos { }
        state.tearDown()
    }
}

/** Whether focus is in a layer, kept outside composition. */
internal class HeldFocus {
    var has = false
}
