package dev.kyralabs.pingogram.feature.chat.ui.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.theme.composerBarColor
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Where a finger that [held] the record button can slide (`docs/DESIGN_SYSTEM.md` §6 "Composer"), on two pills in the
 * bar's color above it: "Slide to cancel" over its start, which goes along as the finger slides there and fades over
 * the second half of the way, and the lock over the button, which grows as it slides up ([drag]). They lie over the
 * messages, solid, so whatever is behind them can't be seen through them, and take no room, so nothing moves as a
 * recording starts. Placed in the box around the bar and its margin.
 */
@Composable
internal fun BoxScope.HeldRecordingHints(
    held: Boolean,
    drag: RecordDrag,
) {
    val spacing = MaterialTheme.spacing
    // The bar's margin and its padding: the lock is centred on the button, both as wide as a touch target.
    val inBar = spacing.small * 2
    Hint(
        visible = held,
        modifier =
            Modifier
                .align(Alignment.TopStart)
                .above(gap = 0.dp)
                .padding(start = inBar, end = inBar * 2 + MaterialTheme.sizes.composerAction),
    ) { SlideToCancel(drag) }
    Hint(
        visible = held,
        modifier = Modifier.align(Alignment.TopEnd).above(gap = spacing.small).padding(end = inBar),
    ) { SlideToLock(drag) }
}

/** [content], which rises out of the bar and fades in while [visible], and only fades as it goes. */
@Composable
private fun Hint(
    visible: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(motion.fastSpatialSpec()) { it / 2 } + fadeIn(motion.defaultEffectsSpec()),
        exit = fadeOut(motion.fastEffectsSpec()),
    ) { content() }
}

@Composable
private fun SlideToCancel(drag: RecordDrag) {
    val spacing = MaterialTheme.spacing
    val cancelDistance = MaterialTheme.sizes.recordingCancelDistance
    val layoutDirection = LocalLayoutDirection.current
    HintPill(
        Modifier.graphicsLayer {
            val left = 1f - (drag.towardStart / cancelDistance.toPx()).coerceIn(0f, 1f)
            alpha = (left / CANCEL_FADE).coerceAtMost(1f)
            val shift = drag.towardStart / 2
            translationX = if (layoutDirection == LayoutDirection.Ltr) -shift else shift
        },
    ) {
        Row(
            modifier =
                Modifier
                    .padding(start = spacing.small, end = spacing.medium)
                    .padding(vertical = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_chevron_left),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.voice_slide_to_cancel),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun SlideToLock(drag: RecordDrag) {
    val spacing = MaterialTheme.spacing
    val lockDistance = MaterialTheme.sizes.recordingLockDistance
    HintPill {
        Column(
            modifier = Modifier.padding(spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_lock_open),
                contentDescription = stringResource(R.string.voice_slide_to_lock),
                modifier =
                    Modifier.graphicsLayer {
                        val scale = 1f + (drag.up / lockDistance.toPx()).coerceIn(0f, 1f) * LOCK_GROWTH
                        scaleX = scale
                        scaleY = scale
                    },
            )
            Icon(
                painter = painterResource(UiR.drawable.ic_keyboard_arrow_up),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A pill of the bar's color and elevation. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // ContainerExpandedElevationWithFab
@Composable
private fun HintPill(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = composerBarColor(),
        shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        content = content,
    )
}

/** Lays it out [gap] above its place, past what holds it, where it takes no height. */
private fun Modifier.above(gap: Dp): Modifier =
    layout { measurable, constraints ->
        val unbounded = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = Constraints.Infinity)
        val placeable = measurable.measure(unbounded)
        layout(placeable.width, 0) { placeable.place(0, -placeable.height - gap.roundToPx()) }
    }

/** The last part of the way to cancel, over which "Slide to cancel" fades. */
private const val CANCEL_FADE = 0.5f

/** How much the lock grows as the finger reaches the lock distance. */
private const val LOCK_GROWTH = 0.4f
