package dev.kyralabs.pingogram.feature.media.editing

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.semantics.CustomAccessibilityAction
import dev.kyralabs.pingogram.feature.media.ui.zoom.PinchLimits

/**
 * Pinching and panning a photo, shared by the sticker maker and the photo editor: [onChange] with each step's zoom
 * and pan while the fingers are down, [onEnd] once they lift, whether anything changed. One finger pans only while
 * [oneFingerPans]; otherwise it is left to what lies under it. A gesture something above took (consumed) does nothing.
 * [limits] are what a pinch feels where the photo zooms no further, for [onChange] to tell.
 */
internal suspend fun PointerInputScope.pinchPanGestures(
    oneFingerPans: Boolean,
    limits: PinchLimits,
    onChange: (zoom: Float, pan: Offset) -> Unit,
    onEnd: (changed: Boolean) -> Unit,
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        limits.start()
        var changed = false
        var taken = false
        do {
            val event = awaitPointerEvent()
            if (event.changes.any { it.isConsumed }) {
                taken = true
                break
            }
            if (oneFingerPans || event.changes.count { it.pressed } > 1) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) {
                    onChange(zoom, pan)
                    event.changes.forEach { it.consume() }
                    changed = true
                }
            }
        } while (event.changes.any { it.pressed })
        if (!taken) onEnd(changed)
    }
}

/** A screen reader's "Zoom in" and "Zoom out" ([zoomIn], [zoomOut]): [onZoom] with the factor of one step. */
internal fun zoomActions(
    zoomIn: String,
    zoomOut: String,
    onZoom: (factor: Float) -> Unit,
): List<CustomAccessibilityAction> =
    listOf(
        CustomAccessibilityAction(zoomIn) {
            onZoom(ZOOM_STEP)
            true
        },
        CustomAccessibilityAction(zoomOut) {
            onZoom(1f / ZOOM_STEP)
            true
        },
    )

/** Whether this size is known: a picture's, not a brush's. */
internal fun Size.isSpecified() = this != Size.Unspecified && width > 0f && height > 0f

/** How many times wider than tall the painter's picture is; 1 while that is unknown. */
internal fun Painter.aspect(): Float = intrinsicSize.takeIf { it.isSpecified() }?.let { it.width / it.height } ?: 1f

/** How much one zoom action of screen readers zooms in or out. */
private const val ZOOM_STEP = 1.25f
