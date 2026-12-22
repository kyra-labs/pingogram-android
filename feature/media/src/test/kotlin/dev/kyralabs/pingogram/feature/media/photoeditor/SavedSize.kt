package dev.kyralabs.pingogram.feature.media.photoeditor

import android.os.Bundle
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool

/** How many bytes [handle] takes in a parcel, as Android writes a screen's saved state. */
internal fun savedSize(handle: SavedStateHandle): Int {
    val bundle = Bundle()
    handle.keys().forEach { key ->
        when (val value = handle.get<Any>(key)) {
            is String -> bundle.putString(key, value)
            is Int -> bundle.putInt(key, value)
            is Boolean -> bundle.putBoolean(key, value)
            is ArrayList<*> -> bundle.putParcelableArrayList(key, ArrayList(value.map { it as Bundle }))
            is Bundle -> bundle.putBundle(key, value)
            else -> error("Nothing else is saved: $key")
        }
    }
    val parcel = Parcel.obtain()
    return try {
        parcel.writeBundle(bundle)
        parcel.dataSize()
    } finally {
        parcel.recycle()
    }
}

/** The [index]th of a long drawing's lines, a zigzag of [pairs] points. */
internal fun longLine(
    index: Int,
    pairs: Int,
) = PhotoStroke(
    tool = if (index % 2 == 0) StrokeTool.Pen else StrokeTool.Marker,
    color = -index,
    width = 0.01f,
    points = FloatArray(pairs * 2) { (index + it % 2 + it / 2f) / (pairs + index + 2) },
)
