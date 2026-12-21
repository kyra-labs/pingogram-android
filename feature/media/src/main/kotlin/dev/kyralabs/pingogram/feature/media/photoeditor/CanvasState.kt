package dev.kyralabs.pingogram.feature.media.photoeditor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.feature.media.photoeditor.CropGeometry.toRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What the editor's canvas holds while it shows the edit, all read in the draw phase: the frame as drawn (moving to
 * each new one, or held under the finger, [dragged]), the photo's last turn and flip playing out, the change of mode
 * ([cropShown], 1 while cropping and 0 while drawing), how it is zoomed ([view]), the canvas's size, for a screen
 * reader's zoom, the finished [lines], and where the photo shows, as cut ([cut]).
 */
@Stable
internal class CanvasState(
    frame: Rect,
    cropping: Boolean,
    val lines: StrokeLayer,
) {
    val frame = Animatable(frame, Rect.VectorConverter)
    val cropShown = Animatable(if (cropping) 1f else 0f)
    val turn = Animatable(0f)
    val mirror = Animatable(1f)
    var dragged by mutableStateOf<Rect?>(null)
    var view by mutableStateOf(Viewport())
    var canvasSize by mutableStateOf(Size.Zero)
    private var shownEdit: PhotoEdit? = null
    private val cutPath = Path()
    private var cutAt = Rect.Zero
    private var cutRadius = -1f

    /** The frame as drawn, fractions of the photo as shown. */
    val shownFrame: Rect get() = dragged ?: frame.value

    /** Where the whole photo, [aspect] times wider than tall as shown, is drawn on a canvas of [size]. */
    fun place(
        size: Size,
        aspect: Float,
        margin: Float,
    ): Rect = CropGeometry.photo(Fitting(size, margin), aspect, shownFrame, view, cropShown.value)

    /** The photo's cut, [clip] with corners of [radius]: one path, built again only when the cut changes. */
    fun cut(
        clip: Rect,
        radius: Float,
    ): Path {
        if (clip != cutAt || radius != cutRadius) {
            cutPath.rewind()
            cutPath.addRoundRect(RoundRect(clip, CornerRadius(radius)))
            cutAt = clip
            cutRadius = radius
        }
        return cutPath
    }

    /**
     * Follows [edit]: a new frame moves there on the fast spatial spring; a turn or a flip turns or mirrors the photo
     * on the default one (in [scope], so the next edit does not stop it halfway) and starts the zoom over. A change to
     * [cropping] moves [cropShown] on the default spatial spring.
     */
    @Composable
    fun Follow(
        edit: PhotoEdit,
        cropping: Boolean,
        scope: CoroutineScope,
    ) {
        val motion = MaterialTheme.motionScheme
        LaunchedEffect(cropping) { cropShown.animateTo(if (cropping) 1f else 0f, motion.defaultSpatialSpec()) }
        LaunchedEffect(edit) {
            val before = shownEdit ?: edit
            shownEdit = edit
            val target = CropFrame.shown(edit).toRect()
            val turns = (edit.quarterTurns - before.quarterTurns + TURNS) % TURNS
            if (turns == 0 && before.flipped == edit.flipped) {
                frame.animateTo(target, motion.fastSpatialSpec())
                return@LaunchedEffect
            }
            frame.snapTo(target)
            view = Viewport()
            scope.launch {
                if (before.flipped != edit.flipped) {
                    mirror.snapTo(-1f)
                    mirror.animateTo(1f, motion.defaultSpatialSpec())
                } else {
                    turn.snapTo(if (turns == TURNS - 1) -QUARTER else QUARTER * turns)
                    turn.animateTo(0f, motion.defaultSpatialSpec())
                }
            }
        }
    }

    private companion object {
        const val TURNS = 4
        const val QUARTER = 90f
    }
}

/**
 * The canvas's colours and sizes, in pixels: read in composition, drawn in the draw phase. A lifted line keeps the
 * points it needs to stay within [thinning] of the finger's path.
 */
@Stable
internal data class CanvasLook(
    val frame: Color,
    val scrim: Color,
    val corner: CornerSize,
    val margin: Float,
    val line: Float,
    val handle: Float,
    val handleLength: Float,
    val thinning: Float,
)
