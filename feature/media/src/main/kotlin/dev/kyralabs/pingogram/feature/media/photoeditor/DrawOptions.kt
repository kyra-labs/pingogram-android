package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.ui.theme.DrawingInk
import dev.kyralabs.pingogram.core.ui.theme.rememberMorphShape
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.media.R
import kotlin.math.roundToInt

/**
 * Draw's options (`docs/adr/0054-photo-editor.md` §7): Pen, Marker and Eraser as connected `ToggleButton`s (icons,
 * named in a `PlainTooltip` and for screen readers, so they keep their size at any font scale and in landscape), the
 * inks as a scrolling row of swatches the size of a touch target (the chosen one morphs from a circle to
 * `MaterialShapes.Cookie9Sided` with a ring in `primary`; the eraser needs no ink), and the size as a `Slider` with
 * five stops, a dot beside it as wide as the pen draws. A new tool or size ticks (`SegmentTick`).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DrawOptions(
    state: PhotoEditorUiState,
    onEvent: (PhotoEditorEvent) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val drawing = state.drawing
    val haptics = LocalHapticFeedback.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            listOf(
                Triple(DrawTool.Pen, R.drawable.ic_pen, R.string.photo_editor_pen),
                Triple(DrawTool.Marker, R.drawable.ic_marker, R.string.photo_editor_marker),
                Triple(DrawTool.Eraser, R.drawable.ic_eraser, R.string.photo_editor_eraser),
            ).forEachIndexed { index, (tool, icon, label) ->
                val text = stringResource(label)
                // The row's weight goes on a box of its own: the tooltip's anchor does not pass it on.
                Box(Modifier.weight(1f)) {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = { PlainTooltip { Text(text) } },
                        state = rememberTooltipState(),
                    ) {
                        ToggleButton(
                            checked = drawing.tool == tool,
                            onCheckedChange = {
                                if (tool != drawing.tool) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                onEvent(PhotoEditorEvent.ChooseTool(tool))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                            shapes = connectedShapes(index, count = 3),
                        ) { Icon(painterResource(icon), text, Modifier.size(MaterialTheme.sizes.avatarInline)) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()) {
            Ink.entries.forEach { ink ->
                InkSwatch(ink, chosen = ink == drawing.ink, enabled = enabled && drawing.tool != DrawTool.Eraser) {
                    onEvent(PhotoEditorEvent.ChooseInk(ink))
                }
            }
        }
        SizeSlider(drawing, enabled, onEvent)
    }
}

/** [ink] as a swatch named for screen readers: a circle, or, [chosen], a 9-sided cookie in a `primary` ring. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InkSwatch(
    ink: Ink,
    chosen: Boolean,
    enabled: Boolean,
    onChoose: () -> Unit,
) {
    val shape = rememberMorphShape(MaterialShapes.Circle, MaterialShapes.Cookie9Sided, morphed = chosen)
    val name = ink.label()
    val colors = MaterialTheme.colorScheme
    val ring = if (chosen) MaterialTheme.sizes.avatarRing else Dp.Hairline
    val ringColor = if (chosen) colors.primary else colors.outlineVariant
    Box(
        Modifier
            .size(LocalMinimumInteractiveComponentSize.current)
            .clip(CircleShape)
            .selectable(selected = chosen, enabled = enabled, role = Role.RadioButton, onClick = onChoose)
            .semantics { contentDescription = name }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(MaterialTheme.spacing.extraSmall + ring / 2)
            .drawBehind {
                drawOutline(
                    shape.createOutline(size, layoutDirection, this),
                    ringColor,
                    style = Stroke(ring.toPx()),
                )
            }.padding(ring / 2 + MaterialTheme.spacing.extraSmall)
            .background(ink.color(colors), shape),
    )
}

/**
 * The five sizes as a `Slider`'s stops, a tick on each, and a dot as wide as the pen draws in the chosen ink. One
 * slider state for the slider's life, so a drag goes on across the stops; a size set elsewhere moves it.
 */
@Composable
private fun SizeSlider(
    drawing: DrawSettings,
    enabled: Boolean,
    onEvent: (PhotoEditorEvent) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val name = stringResource(R.string.photo_editor_size)
    val value = stringResource(R.string.photo_editor_size_value, drawing.size + 1, DrawSettings.SIZES)
    val largest = DrawingInk.Sizes.last()
    val slider =
        remember {
            // The value, the steps between the ends, and the range: one step per size.
            SliderState(drawing.size.toFloat(), DrawSettings.SIZES - 2, 0f..(DrawSettings.SIZES - 1).toFloat())
        }
    LaunchedEffect(drawing.size) {
        if (slider.value.roundToInt() != drawing.size) slider.value = drawing.size.toFloat()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Slider(
            state = slider,
            onValueChange = {
                slider.value = it
                val size = it.roundToInt().coerceIn(0, DrawSettings.SIZES - 1)
                if (size != drawing.size) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onEvent(PhotoEditorEvent.ChooseSize(size))
                }
            },
            modifier =
                Modifier.weight(1f).semantics {
                    contentDescription = name
                    stateDescription = value
                },
            enabled = enabled,
        )
        Box(
            Modifier.padding(start = MaterialTheme.spacing.medium).size(largest),
            contentAlignment = Alignment.Center,
        ) {
            val dot =
                if (drawing.tool == DrawTool.Eraser) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    drawing.ink.color(MaterialTheme.colorScheme)
                }
            Box(
                Modifier
                    .size(DrawingInk.Sizes[drawing.size])
                    .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .background(dot, CircleShape),
            )
        }
    }
}

/** [this] ink's name for screen readers. */
@Composable
private fun Ink.label(): String =
    when (this) {
        Ink.Primary, Ink.Secondary, Ink.Tertiary -> stringResource(R.string.photo_editor_ink_theme, ordinal + 1)
        Ink.White -> stringResource(R.string.photo_editor_ink_white)
        Ink.Black -> stringResource(R.string.photo_editor_ink_black)
        Ink.Red -> stringResource(R.string.photo_editor_ink_red)
        Ink.Yellow -> stringResource(R.string.photo_editor_ink_yellow)
        Ink.Green -> stringResource(R.string.photo_editor_ink_green)
        Ink.Blue -> stringResource(R.string.photo_editor_ink_blue)
    }

/** Material's opacity for a disabled control's content. */
private const val DISABLED_ALPHA = 0.38f
