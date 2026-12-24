package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.flow.first

/**
 * Whether the way in of what this is composed in has ended: the destination's ([LocalNavAnimatedVisibilityScope]), and
 * in a pane over another the pane's own ([LocalCoverEntering]), which starts long after its destination's has ended.
 * What is heavy to compose and not needed for the way in waits for it, so it does not drop the transition's frames: the
 * media viewer's bottom bar (`docs/audit/performance-review-2026-11.md`, M2), a conversation's messages that were not
 * ready when it opened (`docs/audit/smoothness-audit-2026-12.md`, F1). Once true it stays true, also on the way out.
 * True at once without either way in (previews, tests of a screen alone) and for a destination restored on screen.
 */
@Composable
fun rememberEnterSettled(): Boolean {
    val transition = LocalNavAnimatedVisibilityScope.current?.transition
    val entering = LocalCoverEntering.current
    var settled by remember(transition, entering) {
        // Not observed: the effect below waits for it, and what composes this composes once less.
        mutableStateOf(transition == null && !Snapshot.withoutReadObservation { entering() })
    }
    if (!settled) {
        LaunchedEffect(transition, entering) {
            snapshotFlow {
                (transition == null || transition.currentState == EnterExitState.Visible) && !entering()
            }.first { it }
            settled = true
        }
    }
    return settled
}
