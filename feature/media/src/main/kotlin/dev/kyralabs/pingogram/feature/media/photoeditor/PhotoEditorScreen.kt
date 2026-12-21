package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Editing a photo before it is sent (`docs/adr/0054-photo-editor.md` §7): a small `TopAppBar` with Close, "Edit
 * photo" in `titleLargeEmphasized`, Undo and Redo with tooltips, and "Done", a default `Button`; the photo
 * ([PhotoEditorCanvas]) taking the rest, the chosen mode's options and a `HorizontalFloatingToolbar` of the two
 * modes below it, or a `VerticalFloatingToolbar` at the end of a window wider than tall. Says why when the photo
 * cannot be shown, asks before leaving with changes ([DiscardEditsDialog]), and has screen readers say [announcement]
 * politely.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoEditorScreen(
    state: PhotoEditorUiState,
    photo: Painter,
    onEvent: (PhotoEditorEvent) -> Unit,
    modifier: Modifier = Modifier,
    announcement: String = "",
) {
    Scaffold(
        modifier = modifier,
        topBar = { EditorTopBar(state, onEvent) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val spacing = MaterialTheme.spacing
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(spacing.large), verticalAlignment = Alignment.CenterVertically) {
                    EditorPhoto(state, photo, announcement, onEvent, Modifier.weight(1f).fillMaxSize())
                    Column(
                        modifier = Modifier.width(MaterialTheme.sizes.mediaMaxWidth).padding(start = spacing.large),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { ModeOptions(state, onEvent) }
                    VerticalFloatingToolbar(expanded = true) { ModeToggles(state, onEvent, vertical = true) }
                }
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    EditorPhoto(state, photo, announcement, onEvent, Modifier.weight(1f).fillMaxWidth())
                    Column(
                        modifier =
                            Modifier
                                .widthIn(max = MaterialTheme.sizes.contentMaxWidth)
                                .padding(spacing.large),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.medium),
                    ) {
                        ModeOptions(state, onEvent)
                        HorizontalFloatingToolbar(expanded = true) { ModeToggles(state, onEvent, vertical = false) }
                    }
                }
            }
        }
    }
    if (state.discarding) DiscardEditsDialog(onEvent)
}

/** Close, the title, Undo and Redo, and "Done" once the photo shows. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorTopBar(
    state: PhotoEditorUiState,
    onEvent: (PhotoEditorEvent) -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                text = stringResource(R.string.photo_editor_title),
                modifier = Modifier.semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        navigationIcon = {
            TooltipIconButton(R.string.photo_editor_close, UiR.drawable.ic_close) { onEvent(PhotoEditorEvent.Close) }
        },
        actions = {
            TooltipIconButton(R.string.photo_editor_undo, UiR.drawable.ic_undo, enabled = state.canUndo) {
                onEvent(PhotoEditorEvent.Undo)
            }
            TooltipIconButton(R.string.photo_editor_redo, UiR.drawable.ic_redo, enabled = state.canRedo) {
                onEvent(PhotoEditorEvent.Redo)
            }
            Button(
                onClick = { onEvent(PhotoEditorEvent.Done) },
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small),
                enabled = state.problem == null && state.sourceAspect != null,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    stringResource(R.string.photo_editor_done),
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
    )
}

/** The canvas with [announcement], a delayed indicator until the photo is drawn, or why it cannot be with Close. */
@Composable
private fun EditorPhoto(
    state: PhotoEditorUiState,
    photo: Painter,
    announcement: String,
    onEvent: (PhotoEditorEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val problem = state.problem
        if (problem == null) {
            // What a turn or a flip did, read politely with the photo's description.
            val announced =
                Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    stateDescription = announcement
                }
            PhotoEditorCanvas(state, photo, onEvent, Modifier.fillMaxSize().then(announced))
            if (state.sourceAspect == null) {
                val opening = stringResource(R.string.photo_editor_opening)
                DelayedLoadingIndicator(Modifier.semantics { contentDescription = opening })
            }
        } else {
            Column(
                modifier = Modifier.padding(MaterialTheme.spacing.large),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
            ) {
                Text(
                    text =
                        stringResource(
                            if (problem == PhotoProblem.Missing) {
                                R.string.photo_editor_missing
                            } else {
                                R.string.photo_editor_unreadable
                            },
                        ),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
                FilledTonalButton(onClick = { onEvent(PhotoEditorEvent.Close) }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.photo_editor_close))
                }
            }
        }
    }
}

/** The chosen mode's options, crossfading on the effects springs as the mode changes. */
@Composable
private fun ModeOptions(
    state: PhotoEditorUiState,
    onEvent: (PhotoEditorEvent) -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = state.mode,
        transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
        contentAlignment = Alignment.Center,
        label = "photoEditorOptions",
    ) { mode ->
        when (mode) {
            EditorMode.Crop -> CropOptions(state, onEvent, enabled = state.problem == null)
            EditorMode.Draw -> DrawOptions(state, onEvent, enabled = state.problem == null)
        }
    }
}
