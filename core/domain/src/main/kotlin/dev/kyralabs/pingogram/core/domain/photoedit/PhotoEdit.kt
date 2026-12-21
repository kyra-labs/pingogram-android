package dev.kyralabs.pingogram.core.domain.photoedit

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What the photo editor does to a photo, as data: kept beside the unedited photo and applied to whichever picture is
 * sent, the compressed copy or the original (`docs/adr/0054-photo-editor.md`). The source is flipped left to right
 * first, then turned counter-clockwise [quarterTurns] times; [strokes] are drawn over it. The screen and `core:data`
 * both draw through [matrix] and [strokeMatrix].
 */
data class PhotoEdit(
    val crop: CropRect = CropRect.FULL,
    val quarterTurns: Int = 0,
    val flipped: Boolean = false,
    val strokes: ImmutableList<PhotoStroke> = persistentListOf(),
) {
    init {
        require(quarterTurns in 0 until TURNS) { "quarterTurns is 0 to 3" }
    }

    /** True when the edit changes nothing, so the photo goes as it is. */
    val isIdentity: Boolean get() = crop == CropRect.FULL && quarterTurns == 0 && !flipped && strokes.isEmpty()

    fun turnedCounterClockwise(): PhotoEdit = copy(quarterTurns = (quarterTurns + 1) % TURNS)

    /** Mirrored left to right as it is seen: after an odd number of turns, the source flipped and turned twice more. */
    fun mirrored(): PhotoEdit =
        copy(
            flipped = !flipped,
            quarterTurns = if (quarterTurns % 2 == 1) (quarterTurns + 2) % TURNS else quarterTurns,
        )

    /** The edited picture's size for a [source] of that size, its longer side at most [maxSide], never enlarged. */
    fun outputSize(
        source: PixelSize,
        maxSide: Int,
    ): PixelSize {
        val cropWidth = crop.width * source.width
        val cropHeight = crop.height * source.height
        val width = if (isSideways) cropHeight else cropWidth
        val height = if (isSideways) cropWidth else cropHeight
        val scale = minOf(1f, maxSide / max(width, height))
        return PixelSize(max(1, (width * scale).roundToInt()), max(1, (height * scale).roundToInt()))
    }

    /** From the upright [source]'s pixels to the output's: the crop's corners land on the output's corners. */
    fun matrix(
        source: PixelSize,
        maxSide: Int,
    ): PhotoMatrix {
        val output = outputSize(source, maxSide)
        val boxWidth = (if (isSideways) output.height else output.width).toFloat()
        val boxHeight = (if (isSideways) output.width else output.height).toFloat()
        val cropped =
            PhotoMatrix
                .scale(
                    boxWidth / (crop.width * source.width),
                    boxHeight / (crop.height * source.height),
                ).after(PhotoMatrix.translate(-crop.left * source.width, -crop.top * source.height))
        val mirrored = if (flipped) PhotoMatrix(floatArrayOf(-1f, 0f, boxWidth, 0f, 1f, 0f)).after(cropped) else cropped
        return turn(boxWidth, boxHeight).after(mirrored)
    }

    /** From a [PhotoStroke]'s points (fractions of the [source]) to the output's pixels. */
    fun strokeMatrix(
        source: PixelSize,
        maxSide: Int,
    ): PhotoMatrix = matrix(source, maxSide).after(PhotoMatrix.scale(source.width.toFloat(), source.height.toFloat()))

    private val isSideways: Boolean get() = quarterTurns % 2 == 1

    /** Turns a [width] × [height] box counter-clockwise [quarterTurns] times, keeping it at the origin. */
    private fun turn(
        width: Float,
        height: Float,
    ): PhotoMatrix =
        when (quarterTurns) {
            0 -> PhotoMatrix.IDENTITY
            1 -> PhotoMatrix(floatArrayOf(0f, 1f, 0f, -1f, 0f, width))
            2 -> PhotoMatrix(floatArrayOf(-1f, 0f, width, 0f, -1f, height))
            else -> PhotoMatrix(floatArrayOf(0f, -1f, height, 1f, 0f, 0f))
        }

    private companion object {
        const val TURNS = 4
    }
}
