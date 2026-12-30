package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.PingogramDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.media.R

/**
 * Where a picture can't be shown ([failure]), says so on a pill of the media overlay, over what its page has of it (its
 * blurred minithumbnail, or nothing). A picture sent as a file has "Open in another app" ([onOpenElsewhere]) below it,
 * or beside it in a [short] window. In the middle of the page, but clear of the bottom bar's caption where that, of
 * [barHeight] pixels, reaches higher. Screen readers hear it as it comes; the page says it too ([saysUnreadable]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun UnreadablePicture(
    failure: PictureFailure,
    onOpenElsewhere: (() -> Unit)?,
    barHeight: () -> Int,
    short: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!failure.failed) return
    val spacing = MaterialTheme.spacing
    // Above its caption the bar has an empty gradient, `extraLarge` high, which the message may reach into this far.
    val gradient = with(LocalDensity.current) { spacing.large.roundToPx() }
    Box(
        modifier.fillMaxSize().padding(horizontal = spacing.large),
        contentAlignment = AboveBar { barHeight() - gradient },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.medium, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
            itemVerticalAlignment = Alignment.CenterVertically,
            maxItemsInEachRow = if (short) 2 else 1,
        ) {
            StatusText(
                stringResource(R.string.media_photo_unreadable),
                detail = null,
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            )
            if (onOpenElsewhere != null) {
                FilledTonalButton(onClick = onOpenElsewhere, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.media_open_elsewhere), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** The middle, or right above the [bar]'s height in pixels from the bottom where the middle is not clear of it. */
private class AboveBar(
    private val bar: () -> Int,
) : Alignment {
    override fun align(
        size: IntSize,
        space: IntSize,
        layoutDirection: LayoutDirection,
    ): IntOffset {
        val middle = Alignment.Center.align(size, space, layoutDirection)
        return middle.copy(y = minOf(middle.y, space.height - bar() - size.height).coerceAtLeast(0))
    }
}

/** The page of a picture that can't be shown ([failure]) says so to screen readers, besides what it is. */
@Composable
internal fun Modifier.saysUnreadable(failure: PictureFailure): Modifier {
    if (!failure.failed) return this
    val text = stringResource(R.string.media_photo_unreadable)
    return semantics { stateDescription = text }
}

@PingogramPreviews
@Composable
private fun UnreadablePicturePreview() {
    val failure =
        remember {
            PictureFailure().apply {
                onUnreadable()
                onDevice = true
            }
        }
    PingogramPreview {
        PingogramDarkTheme { UnreadablePicture(failure, onOpenElsewhere = {}, barHeight = { 0 }, short = false) }
    }
}
