package dev.kyralabs.pingogram.core.data.attachment

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoMatrix
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.PixelSize
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * Applies a [PhotoEdit] to a photo file (`docs/adr/0054-photo-editor.md` §2). Only the crop's region is decoded, in
 * bands of at most [BAND_PIXELS] decoded pixels, at the power-of-two sample that keeps it at least the output's size;
 * each band is drawn through the edit's matrix into one output bitmap, then the strokes over it, and the result is
 * written as a fresh JPEG, so no metadata goes with it. The peak is the output bitmap plus one band, whatever the
 * source's size. Blocking: call it on the IO dispatcher; cancelling it stops it between bands.
 */
internal class PhotoEditWriter(
    /** The most pixels a decoded band holds; smaller in tests, to see many bands on a small picture. */
    private val bandPixels: Int = BAND_PIXELS,
    /** Allocates the output bitmap; a seam, so running out of memory can be tested. */
    private val allocate: (width: Int, height: Int) -> Bitmap = { width, height -> createBitmap(width, height) },
) {
    /** [source], stored as [info] says, with [edit] applied, written to [target]: its longer side at most [maxSide]. */
    suspend fun write(
        source: File,
        info: ImageInfo,
        edit: PhotoEdit,
        maxSide: Int,
        target: File,
        quality: Int = JPEG_QUALITY,
    ): EditedPhoto {
        val plan = photoEditPlan(info, edit, maxSide)
        val bitmap =
            try {
                allocate(plan.output.width, plan.output.height)
            } catch (_: OutOfMemoryError) {
                return EditedPhoto.Failed
            }
        return try {
            val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
            val drawing = Drawing(canvas, plan.toOutput.toAndroid(), plan.region, plan.sampleSize)
            when {
                !drawBands(source, drawing) && !drawWhole(source, plan.stored, drawing) -> {
                    EditedPhoto.Unreadable
                }

                else -> {
                    drawStrokes(canvas, edit, plan)
                    val written = bitmap.writeJpeg(target, quality)
                    if (written) EditedPhoto.Written(plan.output.width, plan.output.height) else EditedPhoto.Failed
                }
            }
        } catch (_: OutOfMemoryError) {
            EditedPhoto.Failed
        } finally {
            bitmap.recycle()
        }
    }

    /** Where a decoded part goes: through [toOutput], only within [region], decoded at [sampleSize]. */
    private class Drawing(
        val canvas: Canvas,
        val toOutput: Matrix,
        val region: Rect,
        val sampleSize: Int,
    )

    /**
     * Decodes [Drawing.region] of [source] band by band and draws each; false when the region decoder cannot read
     * [source] (a format it does not know), so it is decoded whole instead.
     */
    private suspend fun drawBands(
        source: File,
        drawing: Drawing,
    ): Boolean {
        val decoder = regionDecoder(source) ?: return false
        val region = drawing.region
        val options = BitmapFactory.Options().apply { inSampleSize = drawing.sampleSize }
        // A few rows more on each side, clipped away when drawn, so filtering leaves no seam between bands.
        val padding = OVERLAP_ROWS * drawing.sampleSize
        return try {
            bandRows(region.top, region.bottom, region.width(), drawing.sampleSize, bandPixels).all { (top, bottom) ->
                currentCoroutineContext().ensureActive()
                val decodedTop = max(region.top, top - padding)
                val decoded = Rect(region.left, decodedTop, region.right, min(region.bottom, bottom + padding))
                val band = decoder.decodeRegion(decoded, options)
                band?.let {
                    val kept = Rect(region.left, top, region.right, bottom)
                    drawing.canvas.drawPart(it, decoded, kept, drawing.toOutput)
                    it.recycle()
                } != null
            }
        } finally {
            decoder.recycle()
        }
    }

    /** [source], [stored] pixels large, decoded whole at the sample size and drawn; false when it cannot be decoded. */
    private suspend fun drawWhole(
        source: File,
        stored: PixelSize,
        drawing: Drawing,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        val options = BitmapFactory.Options().apply { inSampleSize = drawing.sampleSize }
        val whole = BitmapFactory.decodeFile(source.path, options) ?: return false
        drawing.canvas.drawPart(whole, Rect(0, 0, stored.width, stored.height), drawing.region, drawing.toOutput)
        whole.recycle()
        return true
    }

    /** [bitmap], the part [decoded] of the stored source, drawn through [toOutput] where it lies within [kept]. */
    private fun Canvas.drawPart(
        bitmap: Bitmap,
        decoded: Rect,
        kept: Rect,
        toOutput: Matrix,
    ) {
        withSave {
            concat(toOutput)
            clipRect(kept)
            translate(decoded.left.toFloat(), decoded.top.toFloat())
            scale(decoded.width().toFloat() / bitmap.width, decoded.height().toFloat() / bitmap.height)
            drawBitmap(bitmap, 0f, 0f, BITMAP_PAINT)
        }
    }

    /** The [edit]'s strokes over the photo, as [plan] says; the marker's half alpha over a whole stroke at once. */
    private fun drawStrokes(
        canvas: Canvas,
        edit: PhotoEdit,
        plan: PhotoEditPlan,
    ) {
        if (edit.strokes.isEmpty()) return
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        edit.strokes.forEach { stroke ->
            paint.color = stroke.color
            if (stroke.tool == StrokeTool.Marker) paint.alpha = paint.alpha / 2
            paint.strokeWidth = stroke.widthOn(plan.output)
            canvas.drawPath(stroke.path(plan.strokeMatrix), paint)
        }
    }

    private fun PhotoStroke.path(matrix: PhotoMatrix): Path =
        Path().apply {
            val p = points
            moveTo(matrix.mapX(p[0], p[1]), matrix.mapY(p[0], p[1]))
            // A dot is a line of no length: drawn with its round caps.
            if (pointCount == 1) lineTo(matrix.mapX(p[0], p[1]), matrix.mapY(p[0], p[1]))
            for (i in 1 until pointCount) {
                lineTo(matrix.mapX(p[2 * i], p[2 * i + 1]), matrix.mapY(p[2 * i], p[2 * i + 1]))
            }
        }

    private fun regionDecoder(source: File): BitmapRegionDecoder? =
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                BitmapRegionDecoder.newInstance(source.path)
            } else {
                @Suppress("DEPRECATION") // The path overload without isShareable exists from Android 12 only.
                BitmapRegionDecoder.newInstance(source.path, false)
            }
        } catch (_: IOException) {
            null
        }

    private companion object {
        const val BAND_PIXELS = 1 shl 20
        const val OVERLAP_ROWS = 2
        val BITMAP_PAINT = Paint(Paint.FILTER_BITMAP_FLAG)
    }
}

/** What came of writing an edited photo. */
internal sealed interface EditedPhoto {
    data class Written(
        val width: Int,
        val height: Int,
    ) : EditedPhoto

    /** The source cannot be decoded. */
    data object Unreadable : EditedPhoto

    /** The output bitmap cannot be allocated, or the file not written. */
    data object Failed : EditedPhoto
}

private fun PhotoMatrix.toAndroid(): Matrix = Matrix().apply { setValues(values()) }
