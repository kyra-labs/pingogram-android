package dev.kyralabs.pingogram.core.ui.photoedit

import android.os.Bundle
import android.os.Parcel
import dev.kyralabs.pingogram.core.domain.photoedit.CropRect
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A photo edit survives being a bundle, parcelled as saved state is, and a bundle without one reads as none. */
@RunWith(RobolectricTestRunner::class)
class PhotoEditBundleTest {
    @Test
    fun `an edit with a crop, turns, a flip and strokes comes back as it was`() {
        val edit =
            PhotoEdit(
                crop = CropRect(0.1f, 0.2f, 0.85f, 0.9f),
                quarterTurns = 3,
                flipped = true,
                strokes =
                    persistentListOf(
                        PhotoStroke(StrokeTool.Pen, RED, 0.01f, floatArrayOf(0.1f, 0.1f, 0.5f, 0.4f, 0.6f, 0.45f)),
                        PhotoStroke(StrokeTool.Marker, BLUE, 0.03f, floatArrayOf(0.7f, 0.2f)),
                        PhotoStroke(StrokeTool.Pen, RED, 0.02f, floatArrayOf(0.3f, 0.3f, 0.2f, 0.9f)),
                    ),
            )

        assertEquals(edit, PhotoEditBundle.read(PhotoEditBundle.write(edit).parcelled()))
    }

    @Test
    fun `the edit that changes nothing comes back as it was`() {
        assertEquals(PhotoEdit(), PhotoEditBundle.read(PhotoEditBundle.write(PhotoEdit()).parcelled()))
    }

    @Test
    fun `a saved edit comes back whole, or as the path of its file alone`() {
        val whole = SavedPhotoEdit.Whole(PhotoEdit(strokes = persistentListOf(STROKE)))
        val inFile = SavedPhotoEdit.InFile("/cache/uploads/1/edit1.bin")

        assertEquals(whole, PhotoEditBundle.readSaved(PhotoEditBundle.writeSaved(whole).parcelled()))
        assertEquals(inFile, PhotoEditBundle.readSaved(PhotoEditBundle.writeSaved(inFile).parcelled()))
        assertEquals(setOf("file"), PhotoEditBundle.writeSaved(inFile).keySet())
        assertNull(PhotoEditBundle.readSaved(null))
        assertNull(PhotoEditBundle.readSaved(Bundle()))
    }

    @Test
    fun `no bundle, an empty one or one this version cannot read hold no edit`() {
        val written = PhotoEditBundle.write(PhotoEdit(strokes = persistentListOf(STROKE)))

        assertNull(PhotoEditBundle.read(null))
        assertNull(PhotoEditBundle.read(Bundle()))
        assertNull(PhotoEditBundle.read(Bundle(written).apply { putFloatArray("crop", floatArrayOf(0f, 0f, 1f)) }))
        assertNull(PhotoEditBundle.read(Bundle(written).apply { putInt("quarterTurns", 4) }))
        assertNull(PhotoEditBundle.read(Bundle(written).apply { putStringArray("strokeTools", arrayOf("Spray")) }))
        assertNull(PhotoEditBundle.read(Bundle(written).apply { putFloatArray("strokePoints", floatArrayOf(0f)) }))
        assertNull(PhotoEditBundle.read(Bundle(written).apply { putIntArray("strokeColors", intArrayOf()) }))
    }

    @Test
    fun `each request has a result key of its own`() {
        assertEquals("photoEdit.attach-42", PhotoEditBundle.resultKey("attach-42"))
    }

    /** [this] written to a parcel and read back, as a saved state is across process death. */
    private fun Bundle.parcelled(): Bundle {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeBundle(this)
            parcel.setDataPosition(0)
            requireNotNull(parcel.readBundle(javaClass.classLoader))
        } finally {
            parcel.recycle()
        }
    }

    private companion object {
        const val RED = 0xFFE53935.toInt()
        const val BLUE = 0xFF1E88E5.toInt()
        val STROKE = PhotoStroke(StrokeTool.Pen, RED, 0.01f, floatArrayOf(0.1f, 0.1f, 0.5f, 0.4f))
    }
}
