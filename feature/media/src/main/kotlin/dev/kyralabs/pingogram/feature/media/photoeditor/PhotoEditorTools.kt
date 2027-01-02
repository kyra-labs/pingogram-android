package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.kyralabs.pingogram.core.ui.component.performToggle
import dev.kyralabs.pingogram.core.ui.haptics.LocalAppHaptics
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.media.R

/**
 * Crop's options (`docs/adr/0054-photo-editor.md` §7): the ratios as one horizontally scrolling connected group of
 * `ToggleButton`s, one chosen at a time (`ButtonGroupDefaults` connected shapes), "Portrait" for the ratios it swaps,
 * then Rotate and Flip and, at the end, Reset (`TextButton`); the icons are named in a `PlainTooltip`. A new ratio
 * ticks (`SegmentTick`), as a choice in a connected button group does, and "Portrait" as every on/off button
 * (`ToggleOn`, `ToggleOff`; `docs/DESIGN_SYSTEM.md` §5).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CropOptions(
    state: PhotoEditorUiState,
    onEvent: (PhotoEditorEvent) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            CropRatio.entries.forEachIndexed { index, ratio ->
                val label = ratio.label(state.portrait)
                val name = stringResource(R.string.photo_editor_ratio, label)
                ToggleButton(
                    checked = ratio == state.ratio,
                    onCheckedChange = {
                        if (ratio != state.ratio) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onEvent(PhotoEditorEvent.ChooseRatio(ratio))
                    },
                    modifier = Modifier.semantics { contentDescription = name },
                    enabled = enabled,
                    shapes = connectedShapes(index, CropRatio.entries.size),
                ) { Text(label, maxLines = 1) }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WithTooltip(R.string.photo_editor_portrait) {
                IconToggleButton(
                    checked = state.portrait,
                    onCheckedChange = {
                        haptics.performToggle(it)
                        onEvent(PhotoEditorEvent.TogglePortrait)
                    },
                    enabled = enabled && state.ratio.portraitSwaps,
                    shapes = IconButtonDefaults.toggleableShapes(),
                ) { ToolIcon(R.drawable.ic_crop_portrait, R.string.photo_editor_portrait) }
            }
            TooltipIconButton(R.string.photo_editor_rotate, R.drawable.ic_rotate_left, enabled) {
                onEvent(PhotoEditorEvent.Rotate)
            }
            TooltipIconButton(R.string.photo_editor_flip, R.drawable.ic_flip, enabled) {
                onEvent(PhotoEditorEvent.Flip)
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { onEvent(PhotoEditorEvent.Reset) },
                enabled = enabled && !state.edit.isIdentity,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.photo_editor_reset)) }
        }
    }
}

/**
 * "Crop" and "Draw", the editor's modes, as connected `ToggleButton`s in the floating toolbar: icon and label in a
 * row, or the icon alone in a [vertical] toolbar, its label then a `PlainTooltip`'s and the screen reader's.
 * Switching ticks (`SegmentTick`).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ModeToggles(
    state: PhotoEditorUiState,
    onEvent: (PhotoEditorEvent) -> Unit,
    vertical: Boolean,
) {
    val haptics = LocalAppHaptics.current
    listOf(
        Triple(EditorMode.Crop, R.drawable.ic_crop, R.string.photo_editor_crop),
        Triple(EditorMode.Draw, R.drawable.ic_draw, R.string.photo_editor_draw),
    ).forEachIndexed { index, (mode, icon, label) ->
        val toggle =
            @Composable {
                ToggleButton(
                    checked = state.mode == mode,
                    onCheckedChange = {
                        if (mode != state.mode) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onEvent(PhotoEditorEvent.ChooseMode(mode))
                    },
                    enabled = state.problem == null,
                    shapes = connectedShapes(index, count = 2),
                ) {
                    if (vertical) {
                        ToolIcon(icon, label)
                    } else {
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Text(stringResource(label), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                    }
                }
            }
        if (vertical) WithTooltip(label, beside = true) { toggle() } else toggle()
    }
}

/** "Discard your edits?", with "Keep editing" and "Discard" in `error`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiscardEditsDialog(onEvent: (PhotoEditorEvent) -> Unit) {
    BasicAlertDialog(onDismissRequest = { onEvent(PhotoEditorEvent.KeepEditing) }) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(Modifier.padding(MaterialTheme.spacing.extraLarge)) {
                Text(
                    text = stringResource(R.string.photo_editor_discard_title),
                    modifier = Modifier.semantics { heading() },
                    color = AlertDialogDefaults.titleContentColor,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.extraLarge),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small, Alignment.End),
                ) {
                    TextButton(onClick = { onEvent(PhotoEditorEvent.KeepEditing) }, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.photo_editor_keep_editing), textAlign = TextAlign.Center)
                    }
                    TextButton(
                        onClick = { onEvent(PhotoEditorEvent.Discard) },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(R.string.photo_editor_discard), textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

@Composable
private fun ToolIcon(
    icon: Int,
    label: Int,
) = Icon(painterResource(icon), stringResource(label), Modifier.size(MaterialTheme.sizes.avatarInline))

/** The connected group's shapes for the button at [index] of [count]: round outer ends, squarer inner ones. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun connectedShapes(
    index: Int,
    count: Int,
): ToggleButtonShapes =
    when (index) {
        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
        count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
    }

/** An `IconButton` named by [label], for screen readers and in a `PlainTooltip` on a long press or hover. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TooltipIconButton(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = WithTooltip(label) {
    IconButton(onClick = onClick, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            modifier = Modifier.size(MaterialTheme.sizes.avatarInline),
        )
    }
}

/**
 * [content], an icon-only control, named by [label] in a `PlainTooltip` on a long press or hover: below it, or
 * [beside] it, towards the screen's middle, in a vertical toolbar at its end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WithTooltip(
    @StringRes label: Int,
    beside: Boolean = false,
    content: @Composable () -> Unit,
) {
    val text = stringResource(label)
    val position = if (beside) TooltipAnchorPosition.Start else TooltipAnchorPosition.Below
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(position),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
        content = content,
    )
}
