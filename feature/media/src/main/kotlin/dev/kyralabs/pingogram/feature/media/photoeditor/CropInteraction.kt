package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.unit.toSize
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.editing.pinchPanGestures
import dev.kyralabs.pingogram.feature.media.editing.zoomActions
import dev.kyralabs.pingogram.feature.media.photoeditor.CropGeometry.toCrop
import dev.kyralabs.pingogram.feature.media.photoeditor.CropGeometry.toRect
import dev.kyralabs.pingogram.feature.media.ui.zoom.PinchLimits
import kotlin.math.roundToInt

/**
 * One finger on a handle of [canvas]'s frame resizes it, inside it moves it, held in [CanvasState.dragged]; [onFrame]
 * once it lifts, or once two fingers take over (consumed by the pinch, which sees each event first). A touch outside
 * the frame is left to the pinch.
 */
internal suspend fun PointerInputScope.frameGestures(
    canvas: CanvasState,
    aspect: Float,
    ratio: Float?,
    look: CanvasLook,
    onFrame: (CropRect) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        canvas.canvasSize = size.toSize()
        val start = canvas.shownFrame
        val photo = CropGeometry.photo(Fitting(canvas.canvasSize, look.margin), aspect, start, canvas.view, 1f)
        val onScreen = CropGeometry.frame(photo, start)
        val reach = viewConfiguration.minimumTouchTargetSize.width.toPx() / 2f
        val handle = CropGeometry.handleAt(onScreen, down.position, reach, cornersOnly = ratio != null)
        if (handle == null && !onScreen.contains(down.position)) return@awaitEachGesture
        var frame = start.toCrop(aspect)
        var moved = false
        do {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id }
            val going = change != null && change.pressed && event.changes.none { it.isConsumed }
            if (going && change.positionChange() != Offset.Zero) {
                val by = CropGeometry.fractions(photo, change.positionChange())
                frame =
                    if (handle == null) {
                        CropFrame.moved(frame, by.x, by.y)
                    } else {
                        CropFrame.resized(frame, handle, by, aspect, ratio)
                    }
                canvas.dragged = frame.toRect()
                change.consume()
                moved = true
            }
        } while (going)
        if (moved) onFrame(frame) else canvas.dragged = null
    }
}

/** The finger lifted on [frame]: it stays where it is, without a spring, as the view model takes it. */
internal suspend fun CanvasState.settle(frame: CropRect) {
    this.frame.snapTo(frame.toRect())
    dragged = null
}

/** Two fingers zoom and pan the photo under the frame, which feels its [limits]; one is left to the frame. */
internal suspend fun PointerInputScope.pinches(
    canvas: CanvasState,
    aspect: Float,
    look: CanvasLook,
    limits: PinchLimits,
) = pinchPanGestures(
    oneFingerPans = false,
    limits = limits,
    onChange = { zoom, pan ->
        val before = canvas.view.zoom
        canvas.zoom(zoom, pan, size.toSize(), aspect, look.margin)
        limits.zoomed(before, canvas.view.zoom, 1f..CropGeometry.ZOOM_MAX)
    },
    onEnd = {},
)

/** Zooms by [factor] about the canvas's centre and pans by [pan], no further than the photo, on a canvas of [size]. */
internal fun CanvasState.zoom(
    factor: Float,
    pan: Offset,
    size: Size,
    aspect: Float,
    margin: Float,
) {
    canvasSize = size
    view = view.zoomed(factor, pan, Fitting(size, margin).fit(aspect).size)
}

/** "Crop, 4 : 3, 80% of the photo": the ratio and how much of the photo the frame keeps. */
@Composable
internal fun cropDescription(
    state: PhotoEditorUiState,
    shown: CropRect,
): String =
    stringResource(
        R.string.photo_editor_crop_description,
        state.ratio.label(state.portrait),
        (shown.width * shown.height * PERCENT).roundToInt(),
    )

/** Move left, right, up and down, larger and smaller ([onFrame] with the frame each makes), then zoom in and out. */
@Composable
internal fun cropActions(
    shown: CropRect,
    aspect: Float,
    canvas: CanvasState,
    look: CanvasLook,
    onFrame: (CropRect) -> Unit,
): List<CustomAccessibilityAction> {
    val step = CropFrame.MOVE_STEP
    val moves =
        listOf(
            R.string.photo_editor_move_left to Offset(-step, 0f),
            R.string.photo_editor_move_right to Offset(step, 0f),
            R.string.photo_editor_move_up to Offset(0f, -step),
            R.string.photo_editor_move_down to Offset(0f, step),
        ).map { (label, by) ->
            CustomAccessibilityAction(stringResource(label)) {
                onFrame(CropFrame.moved(shown, by.x, by.y))
                true
            }
        }
    val sizes =
        listOf(
            R.string.photo_editor_larger to CropFrame.SCALE_STEP,
            R.string.photo_editor_smaller to 1f / CropFrame.SCALE_STEP,
        ).map { (label, factor) ->
            CustomAccessibilityAction(stringResource(label)) {
                onFrame(CropFrame.scaled(shown, factor, aspect))
                true
            }
        }
    val zoom =
        zoomActions(stringResource(R.string.photo_editor_zoom_in), stringResource(R.string.photo_editor_zoom_out)) {
            canvas.zoom(it, Offset.Zero, canvas.canvasSize, aspect, look.margin)
        }
    return moves + sizes + zoom
}

/** The ratio as its button and screen readers name it: "Free", "Original", "Square" or "4 : 3", "3 : 4"… */
@Composable
internal fun CropRatio.label(portrait: Boolean): String =
    when (this) {
        CropRatio.Free -> {
            stringResource(R.string.photo_editor_ratio_free)
        }

        CropRatio.Original -> {
            stringResource(R.string.photo_editor_ratio_original)
        }

        CropRatio.Square -> {
            stringResource(R.string.photo_editor_ratio_square)
        }

        else -> {
            if (portrait) {
                stringResource(R.string.photo_editor_ratio_value, short, long)
            } else {
                stringResource(R.string.photo_editor_ratio_value, long, short)
            }
        }
    }

private const val PERCENT = 100
