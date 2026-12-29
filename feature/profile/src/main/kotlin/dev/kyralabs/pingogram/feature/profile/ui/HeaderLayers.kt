package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.round
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.domain.model.Photo
import kotlin.math.roundToInt

/**
 * The header's layers: its [tint], then the pulled [parts] ([layer], empty at rest), then the [bar]. The header is as
 * tall as it is pulled but tells its page the bar's own height, so a pull measures nothing below it again.
 */
@Composable
internal fun HeaderLayers(
    parts: HeaderParts,
    tint: Color,
    modifier: Modifier = Modifier,
    layer: @Composable () -> Unit,
    bar: @Composable () -> Unit,
) {
    val pull = parts.pull
    val tintShape = MaterialTheme.shapes.extraLarge.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize)
    val shown = if (pull?.isLifted == true) Modifier.onlyTopRow(parts) else Modifier
    Layout(
        contents =
            listOf(
                { if (tint != Color.Transparent) Box(Modifier.clip(tintShape).background(tint)) },
                layer,
                { Box(Modifier.onPlaced { parts.bar = it }.then(shown)) { bar() } },
            ),
        modifier =
            modifier
                .semantics { isTraversalGroup = true }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height - (pull?.shift ?: 0)) { placeable.place(0, 0) }
                },
    ) { (tints, pulled, bars), constraints ->
        val barPlaceable = bars.first().measure(constraints)
        parts.page = IntSize(barPlaceable.width, constraints.maxHeight)
        val height = barPlaceable.height + (pull?.shift ?: 0)
        val tintPlaceable = tints.firstOrNull()?.measure(Constraints.fixed(barPlaceable.width, height))
        val places = if (pull == null) emptyList() else measurePulled(pulled, parts, pull, height)
        layout(barPlaceable.width, height) {
            tintPlaceable?.place(0, 0)
            places.forEach { (part, at) -> part.place(at) }
            places.firstOrNull()?.let { (picture, at) ->
                parts.pulledPicture = IntRect(at, IntSize(picture.width, picture.height))
            }
            barPlaceable.place(0, 0)
            if (places.isNotEmpty() && !parts.isAsMeasured(places[1].first, places[2].first)) pull?.drop()
        }
    }
}

/** [parts] as the layer behind the bar shows them for [header], read after the bar's buttons, as at rest. */
@Composable
internal fun PulledParts(
    parts: HeaderParts,
    header: ProfileHeader,
    nameColor: Color,
    onOpenPhoto: ((photoId: Long) -> Unit)?,
    sharpPhoto: Photo?,
) {
    SideEffect { parts.onTapPicture = { header.photo?.let { onOpenPhoto?.invoke(it.id) } } }
    val afterButtons =
        Modifier.semantics {
            isTraversalGroup = true
            traversalIndex = 1f
        }
    Box(afterButtons, propagateMinConstraints = true) {
        parts.picture(header, false, onOpenPhoto, sharpPhoto)
    }
    Box(afterButtons) { CompositionLocalProvider(LocalContentColor provides nameColor) { parts.name(header) } }
    Box(afterButtons) { parts.status(header) }
}

/**
 * The [pulled] picture, name and status, each with its place in a header that is [height] tall. The picture grows from
 * its place in the bar to the page's whole width at its top edge, and only taller from there; the others stay as far
 * under it as they were. Dropped back to rest if they no longer fit the room that was measured.
 */
private fun measurePulled(
    pulled: List<Measurable>,
    parts: HeaderParts,
    pull: HeaderPicturePull,
    height: Int,
): List<Pair<Placeable, IntOffset>> {
    if (pulled.isEmpty()) return emptyList()
    val (picture, name, status) = pulled
    val rest = parts.pictureRest
    val width = parts.page.width
    val least = (rest.size.width * LEAST_SIZE).roundToInt()
    val side = lerp(rest.size.width.toFloat(), width.toFloat(), pull.progress).roundToInt().coerceIn(least, width)
    val center = lerp(rest.left + rest.size.width / 2f, width / 2f, pull.progress.coerceAtMost(1f))
    val bottom = height + rest.fromBottom + rest.size.height
    val top = if (side == width) 0 else bottom - side
    return listOf(
        picture.measure(Constraints.fixed(side, bottom - top)) to IntOffset((center - side / 2f).roundToInt(), top),
        name.measureAt(parts.nameRest, height),
        status.measureAt(parts.statusRest, height),
    )
}

/** This part as the bar measured it, where [rest] has it up from the header's bottom edge, on the same middle. */
private fun Measurable.measureAt(
    rest: RestingPlace,
    height: Int,
): Pair<Placeable, IntOffset> {
    val placeable = measure(rest.constraints)
    return placeable to IntOffset(rest.left + (rest.size.width - placeable.width) / 2, height + rest.fromBottom)
}

/**
 * Leaves of the bar only its top row, drawn and touched, as the rest is empty and lies over the pulled picture. There
 * the bar passes on the taps that none of its buttons takes and that have the picture under them.
 */
private fun Modifier.onlyTopRow(parts: HeaderParts): Modifier =
    graphicsLayer {
        clip = true
        shape =
            object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ) = Outline.Rectangle(Rect(0f, 0f, size.width, size.height + parts.pictureRest.fromBottom))
            }
    }.pointerInput(parts) {
        detectTapGestures { tap -> if (parts.pulledPicture.contains(tap.round())) parts.onTapPicture() }
    }

/** How small the picture gets as it springs back, beside its size at rest. */
private const val LEAST_SIZE = 2f / 3f
