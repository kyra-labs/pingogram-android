package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.component.GrowingVisibility
import dev.kyralabs.pingogram.core.ui.theme.composerBarColor
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.snapWhenReducedMotion
import kotlinx.coroutines.flow.collectLatest

/** The composer's bar, for tests. */
internal const val COMPOSER_BAR_TEST_TAG = "composer_bar"

// The composer floats over the messages (docs/DESIGN_SYSTEM.md §6): nothing behind it, with or without a wallpaper.

/**
 * The one floating bar that holds the composer: [composerBarColor] at the floating toolbar's elevation,
 * `sizes.composerBar` (64 dp) tall at one line with `extraLargeIncreased` corners, which ease to `extraLarge` on the
 * motion scheme's spatial spring once it is taller ([BarShape]). Every touch on it stays on it (a [Surface] lets none
 * through), so none reaches the messages behind. The surface lies behind [content] and not around it, where it would
 * cut off the button that grows past the bar's edges while it records.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // ContainerExpandedElevationWithFab
@Composable
internal fun ComposerBarSurface(
    modifier: Modifier = Modifier,
    shape: BarShape = rememberBarShape(),
    content: @Composable () -> Unit,
) {
    val color = composerBarColor()
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = MaterialTheme.sizes.composerBar)
                .onSizeChanged { shape.onHeight(it.height) }
                .semantics { isTraversalGroup = true }
                .testTag(COMPOSER_BAR_TEST_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.matchParentSize(),
            shape = shape,
            color = color,
            shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        ) {}
        CompositionLocalProvider(LocalContentColor provides contentColorFor(color), content = content)
    }
}

/**
 * The composer's whole area, transparent: it takes every touch on it and is one group for screen readers, as a
 * [Surface] is and does, but cuts nothing off, so what shows above the bar while it records can lie over the messages.
 */
@Composable
internal fun UnclippedArea(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.semantics { isTraversalGroup = true }.pointerInput(Unit) {},
        propagateMinConstraints = true,
    ) { content() }
}

/**
 * The composer's bar ([ComposerBarSurface]), 8 dp from the window's sides: at its [top] the strip of the message it
 * replies to or edits and the attach menu, over the row of its field and buttons ([content]), aligned to its bottom,
 * 8 dp apart and from the bar's edges. [above] lies over the messages above it. [top] gets the bar's shape, for what
 * draws up to its edges ([clipToBarTop]).
 */
@Composable
internal fun ComposerBarWithTop(
    top: @Composable ColumnScope.(BarShape) -> Unit,
    above: @Composable BoxScope.() -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val gap = MaterialTheme.spacing.small
    val shape = rememberBarShape()
    Box {
        ComposerBarSurface(Modifier.padding(gap), shape) {
            Column {
                top(shape)
                Row(Modifier.fillMaxWidth().padding(gap), Arrangement.spacedBy(gap), Alignment.Bottom, content)
            }
        }
        above()
    }
}

/**
 * The strip of the message the composer replies to or edits ([ComposerBarRow]), while there is one, `spacing.small`
 * from the sides of the bar it is in: it grows in from the top on the motion scheme's spatial spring and fades in on
 * its effects spring, the bar growing with it as one piece, and the last strip shown stays while it leaves.
 */
@Composable
internal fun BarArea(
    bar: ComposerBar?,
    onShow: (messageId: Long) -> Unit,
    onClose: () -> Unit,
    onReplace: () -> Unit,
) {
    var shown by remember { mutableStateOf(bar) }
    if (bar != null) shown = bar
    GrowingVisibility(visible = bar != null) {
        shown?.let {
            val gap = MaterialTheme.spacing.small
            ComposerBarRow(it, onShow, onClose, Modifier.padding(start = gap, top = gap, end = gap), onReplace)
        }
    }
}

/**
 * What sits above the bar (suggestions, inline results) on one card of the bar's color and elevation with `extraLarge`
 * corners, as far from the sides as the bar; nothing while none shows.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // ContainerExpandedElevationWithFab
@Composable
internal fun ComposerCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small),
        shape = MaterialTheme.shapes.extraLarge,
        color = composerBarColor(),
        shadowElevation = FloatingToolbarDefaults.ContainerExpandedElevationWithFab,
        content = content,
    )
}

@Composable
internal fun rememberBarShape(): BarShape {
    val oneLineHeight = with(LocalDensity.current) { MaterialTheme.sizes.composerBar.toPx() }
    val oneLine = MaterialTheme.shapes.extraLargeIncreased
    val taller = MaterialTheme.shapes.extraLarge
    val shape = remember(oneLineHeight, oneLine, taller) { BarShape(oneLineHeight, oneLine, taller) }
    val spec by rememberUpdatedState(snapWhenReducedMotion(MaterialTheme.motionScheme.defaultSpatialSpec<Float>()))
    LaunchedEffect(shape) {
        snapshotFlow { shape.isTaller }.collectLatest { taller ->
            shape.progress?.animateTo(if (taller) 1f else 0f, spec)
        }
    }
    return shape
}

/**
 * The bar's shape: [oneLine] corners while it is as tall as one line of text ([oneLineHeight], pixels), easing to
 * [taller] ones as it grows. The progress is read when the outline is made, so it redraws and recomposes nothing; the
 * first height sets it at once, so a chat opens on its draft without a morph.
 */
@Stable
internal class BarShape(
    private val oneLineHeight: Float,
    private val oneLine: CornerBasedShape,
    private val taller: CornerBasedShape,
) : Shape {
    var isTaller by mutableStateOf(false)
        private set

    /** 0 at one line, 1 when taller; null until the bar is measured. */
    var progress by mutableStateOf<Animatable<Float, AnimationVector1D>?>(null)
        private set

    fun onHeight(height: Int) {
        // A pixel more is rounding, not a line.
        isTaller = height > oneLineHeight + 1
        if (progress == null) progress = Animatable(if (isTaller) 1f else 0f)
    }

    /** The corners' radius in pixels, as the progress is, for a bar of [size] or a part of it as wide. */
    fun radius(
        size: Size,
        density: Density,
    ): Float = lerp(oneLine.topStart.toPx(size, density), taller.topStart.toPx(size, density), progress?.value ?: 0f)

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radius = radius(size, density).coerceIn(0f, size.minDimension / 2)
        return Outline.Rounded(RoundRect(size.toRect(), CornerRadius(radius)))
    }
}
