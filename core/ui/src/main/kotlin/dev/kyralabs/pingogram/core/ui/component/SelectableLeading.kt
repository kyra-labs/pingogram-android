package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.snapWhenReducedMotion

/**
 * A list row's leading picture that is not an avatar, [size] square, with an avatar's selected look
 * (`docs/DESIGN_SYSTEM.md` §13.2): while [selected], its shape (a circle, or a square with [corner] corners) morphs
 * into the selected burst in `primary` with a check in `onPrimary`, on the same springs, snapping with reduced motion.
 * Decorative: the row says whether it is selected.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SelectableLeading(
    selected: Boolean,
    size: Dp,
    corner: CornerSize?,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val polygon =
        remember(corner, size, density) {
            if (corner == null) {
                MaterialShapes.Circle
            } else {
                val side = with(density) { size.toPx() }.coerceAtLeast(1f)
                roundedSquarePolygon(corner.toPx(Size(side, side), density) / side)
            }
        }
    // As in Avatar: the check's painter only once the picture is first selected, kept for the morph back.
    val seen = remember { SelectionSeen() }
    if (selected) seen.value = true
    val check = if (seen.value) painterResource(R.drawable.ic_check) else null
    Box(
        modifier =
            modifier
                .size(size)
                .avatarSelection(
                    selected = selected,
                    avatarShape = polygon,
                    mark = SelectedMark(check, colors.primary, colors.onPrimary),
                    animationSpec = snapWhenReducedMotion(MaterialTheme.motionScheme.defaultSpatialSpec()),
                    fadeSpec = snapWhenReducedMotion(MaterialTheme.motionScheme.defaultEffectsSpec()),
                ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A circle and a rounded square, each at rest and selected, as list rows show them. */
@Composable
internal fun SelectableLeadingShowcase() {
    val colors = MaterialTheme.colorScheme
    val size = MaterialTheme.sizes.avatarMedium
    Row(
        modifier = Modifier.padding(MaterialTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        for (corner in listOf(null, MaterialTheme.shapes.medium.topStart)) {
            for (selected in listOf(false, true)) {
                SelectableLeading(selected = selected, size = size, corner = corner) {
                    val shape = if (corner == null) CircleShape else MaterialTheme.shapes.medium
                    Box(Modifier.matchParentSize().background(colors.primaryContainer, shape))
                }
            }
        }
    }
}

@PingogramPreviews
@Composable
private fun SelectableLeadingPreview() {
    PingogramPreview { SelectableLeadingShowcase() }
}
