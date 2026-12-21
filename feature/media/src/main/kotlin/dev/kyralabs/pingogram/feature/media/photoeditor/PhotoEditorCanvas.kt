package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.editing.aspect
import dev.kyralabs.pingogram.feature.media.editing.pinchPanGestures
import dev.kyralabs.pingogram.feature.media.photoeditor.CropGeometry.toRect
import kotlinx.coroutines.launch

/**
 * The photo as the editor shows it (`docs/adr/0054-photo-editor.md` §6, §7), turned and flipped as [state]'s edit
 * says, on `surfaceContainerLowest`. While cropping: the whole photo, the crop frame in `onSurface` over a 50% `scrim`
 * outside it, and its handles; a handle resizes the frame, a finger inside moves it, two fingers zoom and pan the
 * photo. While drawing: the photo as cropped, with `large` corners, and one finger draws ([strokeInput]). The lines
 * show in both. Gestures change state read in the draw phase and send the frame or the line once the finger lifts;
 * turning, flipping, a new frame and the change of mode move on the motion scheme's springs. Screen readers hear the
 * frame, and move, resize and zoom it through custom actions; while drawing, how many lines there are, and clear them.
 */
@Composable
internal fun PhotoEditorCanvas(
    state: PhotoEditorUiState,
    photo: Painter,
    onEvent: (PhotoEditorEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnEvent by rememberUpdatedState(onEvent)
    val shown = CropFrame.shown(state.edit)
    val cropping = state.mode == EditorMode.Crop
    val layer = rememberGraphicsLayer()
    val canvas = remember { CanvasState(shown.toRect(), cropping, StrokeLayer(layer)) }
    val strokes = remember { CanvasStrokes(canvas) }
    val scope = rememberCoroutineScope()
    canvas.Follow(state.edit, cropping, scope)
    val aspect = state.shownAspect ?: CropFrame.shownAspect(photo.aspect(), state.edit)
    val ratio = state.frameRatio
    val look = canvasLook()
    val pen = strokePen(state.drawing)
    SideEffect { strokes.update(state, aspect, look, pen, currentOnEvent) }
    val lines = state.edit.strokes.size
    val description =
        if (cropping) {
            cropDescription(state, shown)
        } else {
            pluralStringResource(R.plurals.photo_editor_drawing, lines, lines)
        }
    val actions =
        if (cropping) {
            cropActions(shown, aspect, canvas, look) { currentOnEvent(PhotoEditorEvent.Cropped(it)) }
        } else {
            drawingActions(lines) { currentOnEvent(PhotoEditorEvent.ClearDrawing) }
        }
    Box(
        modifier
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .strokeInput(strokes)
            .pointerInput(cropping, aspect, ratio, look) {
                if (cropping) {
                    frameGestures(canvas, aspect, ratio, look) { frame ->
                        scope.launch { canvas.settle(frame) }
                        currentOnEvent(PhotoEditorEvent.Cropped(frame))
                    }
                }
            }.pointerInput(cropping, aspect, look) {
                if (cropping) {
                    pinchPanGestures(
                        oneFingerPans = false,
                        onChange = { zoom, pan -> canvas.zoom(zoom, pan, size.toSize(), aspect, look.margin) },
                        onEnd = {},
                    )
                }
            }.drawBehind { drawEditor(photo, state, aspect, canvas, look) }
            .semantics {
                contentDescription = description
                customActions = actions
            },
    )
}

/** "Clear drawing" for screen readers once there are [lines]. */
@Composable
private fun drawingActions(
    lines: Int,
    onClear: () -> Unit,
): List<CustomAccessibilityAction> {
    val clear = stringResource(R.string.photo_editor_clear_drawing)
    return if (lines > 0) listOf(CustomAccessibilityAction(clear) { true.also { onClear() } }) else listOf()
}

/** The frame and its handles in `onSurface` over the `scrim`, the photo's corners `large` while drawing. */
@Composable
private fun canvasLook(): CanvasLook {
    val density = LocalDensity.current
    return CanvasLook(
        frame = MaterialTheme.colorScheme.onSurface,
        scrim = MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA),
        corner = MaterialTheme.shapes.large.topStart,
        margin = with(density) { LocalMinimumInteractiveComponentSize.current.toPx() / 2f },
        line = with(density) { MaterialTheme.sizes.avatarRing.toPx() },
        handle = with(density) { MaterialTheme.spacing.extraSmall.toPx() },
        handleLength = with(density) { MaterialTheme.spacing.extraLarge.toPx() },
        thinning = density.density * THINNING_DP,
    )
}

/**
 * The photo turned and flipped as [state]'s edit says, with its lines, cut to the crop while drawing, the frame over
 * it while cropping (its edge handles only without a fixed ratio).
 */
private fun DrawScope.drawEditor(
    photo: Painter,
    state: PhotoEditorUiState,
    aspect: Float,
    canvas: CanvasState,
    look: CanvasLook,
) {
    val edit = state.edit
    val cornersOnly = state.frameRatio != null
    val cropping = canvas.cropShown.value
    val place = canvas.place(size, aspect, look.margin)
    val onScreen = CropGeometry.frame(place, canvas.shownFrame)
    rotate(canvas.turn.value, place.center) {
        scale(canvas.mirror.value, 1f, place.center) {
            clipPath(photoCut(place, canvas, look)) {
                drawPhoto(photo, edit, place)
                canvas.lines.draw(this, edit, CropFrame.shownAspect(aspect, edit), place)
            }
            if (cropping > 0f) drawFrame(onScreen, place, look, cropping, cornersOnly)
        }
    }
}

/** Where the photo drawn in [place] shows: all of it while cropping, the crop with `large` corners while drawing. */
internal fun DrawScope.photoCut(
    place: Rect,
    canvas: CanvasState,
    look: CanvasLook,
): Path {
    val cropping = canvas.cropShown.value
    val clip = lerp(CropGeometry.frame(place, canvas.shownFrame), place, cropping)
    val radius = look.corner.toPx(clip.size, this) * (1f - cropping)
    return Path().apply { addRoundRect(RoundRect(clip, CornerRadius(radius))) }
}

/** [photo], stored upright, turned and flipped as [edit] says to fill [place]. */
private fun DrawScope.drawPhoto(
    photo: Painter,
    edit: PhotoEdit,
    place: Rect,
) {
    val sideways = edit.quarterTurns % 2 == 1
    val source = if (sideways) Size(place.height, place.width) else place.size
    withTransform({
        translate(place.center.x, place.center.y)
        rotate(-QUARTER_TURN * edit.quarterTurns, Offset.Zero)
        scale(if (edit.flipped) -1f else 1f, 1f, Offset.Zero)
        translate(-source.width / 2f, -source.height / 2f)
    }) { with(photo) { draw(source) } }
}

/** The scrim outside [frame] on [place], the frame's outline and its handles, [alpha] as the mode changes. */
private fun DrawScope.drawFrame(
    frame: Rect,
    place: Rect,
    look: CanvasLook,
    alpha: Float,
    cornersOnly: Boolean,
) {
    clipRect(frame.left, frame.top, frame.right, frame.bottom, ClipOp.Difference) {
        drawRect(look.scrim, place.topLeft, place.size, alpha = alpha)
    }
    drawRect(look.frame, frame.topLeft, frame.size, alpha = alpha, style = Stroke(look.line))
    val length = minOf(look.handleLength, frame.width / 2f, frame.height / 2f)
    CropHandle.entries.filter { it.isCorner || !cornersOnly }.forEach { handle ->
        val x =
            if (handle.left) {
                frame.left
            } else if (handle.right) {
                frame.right
            } else {
                frame.center.x
            }
        val y =
            if (handle.top) {
                frame.top
            } else if (handle.bottom) {
                frame.bottom
            } else {
                frame.center.y
            }
        val towardX = if (handle.left) length else -length
        val towardY = if (handle.top) length else -length
        when {
            handle.isCorner -> {
                drawHandle(look, alpha, Offset(x, y), Offset(x + towardX, y))
                drawHandle(look, alpha, Offset(x, y), Offset(x, y + towardY))
            }

            handle.top || handle.bottom -> {
                drawHandle(look, alpha, Offset(x - length / 2f, y), Offset(x + length / 2f, y))
            }

            else -> {
                drawHandle(look, alpha, Offset(x, y - length / 2f), Offset(x, y + length / 2f))
            }
        }
    }
}

private fun DrawScope.drawHandle(
    look: CanvasLook,
    alpha: Float,
    from: Offset,
    to: Offset,
) = drawLine(look.frame, from, to, look.handle, StrokeCap.Square, alpha = alpha)

/** How far a lifted line's points may stray from it as kept, in density-independent pixels. */
private const val THINNING_DP = 0.25f

/** The scrim's opacity outside the frame. */
private const val SCRIM_ALPHA = 0.5f

private const val QUARTER_TURN = 90f
