package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import dev.kyralabs.pingogram.core.ui.theme.SNOWFALL_MILLIS
import dev.kyralabs.pingogram.core.ui.theme.SNOW_SWAY_MILLIS
import dev.kyralabs.pingogram.core.ui.theme.SnowPieceAlpha
import dev.kyralabs.pingogram.core.ui.theme.SnowPieceMillis
import dev.kyralabs.pingogram.core.ui.theme.SnowPieceTurn
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * One fall of the holidays' snow in the Chats header: its [pieces], and the [ground] they fade out above. Drawing
 * reads [time] and [visibility], so a frame composes and lays out nothing.
 */
@Stable
internal class Snowfall(
    val pieces: List<SnowPiece>,
) {
    /** How long it has been falling, in milliseconds, up to [SNOWFALL_MILLIS]. */
    var time by mutableFloatStateOf(0f)

    /** 1, or less as the whole snow fades out early. */
    var visibility by mutableFloatStateOf(1f)

    val ground = SnowGround()
}

/**
 * One piece of the snow, the same on every phone: a [shape] one pixel across around the origin, drawn between the
 * smallest and the largest size ([scale], from 0 to 1), [place] from the header's start (0) to its end (1), falling as
 * its [motion] says.
 */
internal class SnowPiece(
    val shape: Path,
    val isTertiary: Boolean,
    val scale: Float,
    val alpha: Float,
    val place: Float,
    val motion: SnowMotion,
)

/**
 * How a piece falls: from [start] for [duration], in milliseconds, its sway [sway] radians in at first, turned by
 * [angle] degrees and by [turn] more at the end.
 */
internal class SnowMotion(
    private val start: Float,
    private val duration: Float,
    private val sway: Float,
    private val angle: Float,
    private val turn: Float,
) {
    /** How much of its way it has fallen at [time]: below 0 before it starts, above 1 once it is through. */
    fun fallen(time: Float): Float = (time - start) / duration

    /** How far it is swayed at [time], from -1 to 1. */
    fun swayed(time: Float): Float = sin(sway + 2 * PI.toFloat() * time / SNOW_SWAY_MILLIS)

    /** How far it is turned, in degrees, once it has [fallen]. */
    fun turned(fallen: Float): Float = angle + turn * fallen
}

/** The snow's [SNOW_PIECES], always the same ones; their paths are built here, once. */
internal fun snowPieces(): List<SnowPiece> {
    val random = Random(SEED)
    val shapes = snowShapes().map { it.toUnitPath() }
    // Each piece has a stretch of the header's width and a stretch of the time of its own, so they never bunch up.
    val places = (0 until SNOW_PIECES).shuffled(random)
    return places.mapIndexed { index, place ->
        val duration = SnowPieceMillis.at(random.nextFloat())
        val shape = index % shapes.size
        SnowPiece(
            shape = shapes[shape],
            isTertiary = index % TERTIARY_EVERY == 0,
            // The dot is a small one.
            scale = if (shape == DOT) 0f else random.nextFloat(),
            alpha = SnowPieceAlpha.at(random.nextFloat()),
            place = (place + random.nextFloat()) / SNOW_PIECES,
            motion =
                SnowMotion(
                    start = (index + random.nextFloat()) / SNOW_PIECES * (SNOWFALL_MILLIS - duration),
                    duration = duration,
                    sway = random.nextFloat() * 2 * PI.toFloat(),
                    angle = random.nextFloat() * FULL_TURN,
                    turn = SnowPieceTurn.at(random.nextFloat()) * if (random.nextBoolean()) 1 else -1,
                ),
        )
    }
}

/** Shapes that are told apart at the snow's sizes: at 8 dp a cookie of nine sides or a clover looks like the dot. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun snowShapes(): List<RoundedPolygon> =
    listOf(
        MaterialShapes.Circle,
        MaterialShapes.SoftBurst,
        MaterialShapes.Cookie6Sided,
        MaterialShapes.Flower,
        MaterialShapes.Cookie4Sided,
    )

/** This shape around the origin, one pixel across however it is turned. */
private fun RoundedPolygon.toUnitPath(): Path {
    val (left, _, right) = calculateMaxBounds()
    val path = toPath().asComposePath()
    val unit =
        Matrix().apply {
            scale(1 / (right - left), 1 / (right - left))
            translate(-centerX, -centerY)
        }
    return path.apply { transform(unit) }
}

private fun ClosedFloatingPointRange<Float>.at(fraction: Float): Float = start + (endInclusive - start) * fraction

/** What the snow never falls behind in the Chats header. */
internal enum class SnowText {
    Title,
    Status,
    Focus,
    Chips,
}

/**
 * Where the header's texts are, for the pieces to fade out above them. The texts report themselves as they are laid
 * out ([place]); their bounds are read again in the first frame after that ([measure]), so a frame without a layout
 * allocates nothing. Main thread only.
 */
internal class SnowGround {
    /** The snow's own coordinates, which the bounds are in. */
    var layer: LayoutCoordinates? = null
        set(value) {
            field = value
            isStale = true
        }

    private val texts = arrayOfNulls<LayoutCoordinates>(SnowText.entries.size)
    private val left = FloatArray(texts.size)
    private val top = FloatArray(texts.size) { Float.POSITIVE_INFINITY }
    private val right = FloatArray(texts.size)
    private var isStale = true

    fun place(
        text: SnowText,
        coordinates: LayoutCoordinates,
    ) {
        texts[text.ordinal] = coordinates
        isStale = true
    }

    fun measure() {
        val layer = layer?.takeIf { isStale && it.isAttached } ?: return
        for (index in texts.indices) {
            val text = texts[index]?.takeIf { it.isAttached } ?: continue
            val bounds = layer.localBoundingBoxOf(text)
            left[index] = bounds.left
            // A slot with nothing in it, as the Focus pill's while no profile is on, stops no piece.
            top[index] = if (bounds.isEmpty) Float.POSITIVE_INFINITY else bounds.top
            right[index] = bounds.right
        }
        isStale = false
    }

    /** The top of the first text a piece meets that falls between [from] and [to]; infinity where the way is free. */
    fun topBetween(
        from: Float,
        to: Float,
    ): Float {
        var first = Float.POSITIVE_INFINITY
        for (index in texts.indices) {
            val isInTheWay = texts[index]?.isAttached == true && from < right[index] && to > left[index]
            if (isInTheWay) first = minOf(first, top[index])
        }
        return first
    }
}

internal const val SNOW_PIECES = 20

/** Every third piece is in `tertiary`, the others in `primary`. */
private const val TERTIARY_EVERY = 3

/** The dot's index among the shapes. */
private const val DOT = 0
private const val FULL_TURN = 360f

/** Chosen by eye: the pieces spread over the header without lining up. */
private const val SEED = 2596
