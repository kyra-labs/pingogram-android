package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.composerBarColor
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.BarShape
import dev.kyralabs.pingogram.feature.chat.ui.composer.clipToBarTop
import dev.kyralabs.pingogram.feature.chat.ui.composer.edgeFades
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The composer's attach menu (`REQUIREMENTS.md` FR-C5; `docs/DESIGN_SYSTEM.md` §6 "Attach menu"), in the bar above the
 * field: the [options] in centred rows ([AttachOptions]). The bar grows and shrinks with it as one piece
 * ([AttachMenuState.shown], read in the layout phase), the options moving with the bar's top edge and fading in and
 * out with it. It is never taller than the room below the top bar: options that do not fit scroll, fading out at the
 * edges they go past, within the corners of the [bar].
 *
 * Choosing one closes the menu, and [onPick] gets it at once. A swipe down closes it ([AttachMenuState.swipe]).
 */
@Composable
internal fun ColumnScope.AttachMenuArea(
    menu: AttachMenuState,
    options: ImmutableList<AttachOption>,
    onPick: (AttachOption) -> Unit,
    bar: BarShape,
) {
    if (!menu.isShown) return
    val spacing = MaterialTheme.spacing
    val scroll = rememberScrollState()
    // The jump button and "@" above it, with the room between them and the bar.
    val jumpButtons = ButtonDefaults.MediumContainerHeight * 2 + spacing.medium + spacing.large
    AttachOptions(
        options = options,
        onPick = { option ->
            // Not while it shrinks away, when it was picked from already.
            if (menu.isOpen) {
                menu.close()
                onPick(option)
            }
        },
        modifier =
            Modifier
                // Measured last, so what the strip and the field's row leave is the menu's.
                .weight(1f, fill = false)
                .clipToBarTop(bar)
                .clipToBounds()
                .menuHeight(menu, scroll, WindowInsets.safeDrawing, jumpButtons)
                .graphicsLayer {
                    alpha = menu.shown.coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }.nestedScroll(menu.swipe)
                .edgeFades(scroll, composerBarColor(), spacing.extraLarge)
                .verticalScroll(scroll)
                .fillMaxWidth()
                .padding(start = spacing.small, top = spacing.large, end = spacing.small, bottom = spacing.small)
                .onFocusChanged { menu.hasFocus = it.hasFocus },
        firstOption =
            Modifier
                .focusRequester(menu.optionFocus)
                .focusProperties { if (menu.takesFocus) canFocus = true },
    )
}

/**
 * As tall as the options are, at most the room between the top bar and what is below the composer ([below]: the
 * keyboard or the navigation bar), times how much of the [menu] shows. The options keep their height meanwhile and move
 * with the top edge, so they are not measured anew in every frame.
 */
private fun Modifier.menuHeight(
    menu: AttachMenuState,
    scroll: ScrollState,
    below: WindowInsets,
    jumpButtons: Dp,
): Modifier =
    layout { measurable, constraints ->
        val room = (constraints.maxHeight - menu.topBarHeight - below.getBottom(this)).coerceAtLeast(0)
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = room))
        menu.onMeasured(placeable.height, room, isCut = scroll.maxValue > 0, jumpButtons.roundToPx())
        layout(placeable.width, (placeable.height * menu.shown).roundToInt().coerceIn(0, room)) {
            placeable.place(0, 0)
        }
    }

/**
 * The [options] as tiles of one width, the widest label's, wrapping into centred rows (owner decision 2026-12-04):
 * none behind a "More", and their labels whole, on two lines where one is wider than the bar (large font scales).
 * [firstOption] goes on the first one's button.
 */
@Composable
internal fun AttachOptions(
    options: ImmutableList<AttachOption>,
    onPick: (AttachOption) -> Unit,
    modifier: Modifier = Modifier,
    firstOption: Modifier = Modifier,
) {
    val labels = options.map { stringResource(it.label) }
    val tileWidth = rememberTileWidth(labels)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
    ) {
        options.forEachIndexed { index, option ->
            key(option) {
                AttachTile(
                    option = option,
                    label = labels[index],
                    onClick = { onPick(option) },
                    modifier = Modifier.width(tileWidth),
                    button = if (index == 0) firstOption else Modifier,
                )
            }
        }
    }
}

/** The widest of [labels] on one line in `labelLarge`, and at least a medium icon button's width. */
@Composable
private fun rememberTileWidth(labels: List<String>): Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val buttonWidth = IconButtonDefaults.mediumContainerSize().width
    return remember(labels, style, measurer, density, buttonWidth) {
        val widest = labels.maxOfOrNull { measurer.measure(it, style, maxLines = 1).size.width } ?: 0
        maxOf(with(density) { widest.toDp() }, buttonWidth)
    }
}

/**
 * One option: a filled tonal icon button of the medium height, in the Expressive shapes that morph while pressed,
 * filling the tile's width, and the [label] below in `labelLarge`, wrapping rather than cut. Screen readers hear the
 * button by the label, once.
 */
@Composable
private fun AttachTile(
    option: AttachOption,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    button: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier =
                button
                    .fillMaxWidth()
                    .height(IconButtonDefaults.mediumContainerSize().height),
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                painter = painterResource(option.icon),
                contentDescription = label,
                modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
            )
        }
        Text(
            text = label,
            modifier = Modifier.clearAndSetSemantics {},
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

internal val AttachOption.label: Int
    @StringRes get() =
        when (this) {
            AttachOption.Gallery -> R.string.attach_gallery
            AttachOption.Camera -> R.string.attach_camera
            AttachOption.Video -> R.string.attach_video
            AttachOption.File -> R.string.attach_file
            AttachOption.Location -> R.string.attach_location
            AttachOption.Contact -> R.string.attach_contact
            AttachOption.Poll -> R.string.attach_poll
            AttachOption.Checklist -> R.string.attach_checklist
        }

private val AttachOption.icon: Int
    @DrawableRes get() =
        when (this) {
            AttachOption.Gallery -> UiR.drawable.ic_photo_library_filled
            AttachOption.Camera -> UiR.drawable.ic_photo_camera_filled
            AttachOption.Video -> UiR.drawable.ic_videocam_filled
            AttachOption.File -> UiR.drawable.ic_description_filled
            AttachOption.Location -> UiR.drawable.ic_location_on_filled
            AttachOption.Contact -> UiR.drawable.ic_person_filled
            AttachOption.Poll -> UiR.drawable.ic_poll_filled
            AttachOption.Checklist -> UiR.drawable.ic_checklist
        }

@PingogramPreviews
@Preview(name = "Narrow", widthDp = NARROW_PREVIEW_WIDTH)
@Preview(name = "Narrow, font scale 200%", widthDp = NARROW_PREVIEW_WIDTH, fontScale = 2f)
@Preview(name = "Expanded", widthDp = EXPANDED_PREVIEW_WIDTH)
@Composable
private fun AttachOptionsPreview() {
    PingogramPreview {
        AttachOptions(
            options = AttachOption.entries.toImmutableList(),
            onPick = {},
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.large),
        )
    }
}

private const val NARROW_PREVIEW_WIDTH = 320
private const val EXPANDED_PREVIEW_WIDTH = 840
