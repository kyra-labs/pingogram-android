package dev.kyralabs.pingogram.core.data.attachment

import dev.kyralabs.pingogram.core.domain.photoedit.PhotoStroke
import dev.kyralabs.pingogram.core.domain.photoedit.StrokeTool
import java.io.DataInputStream
import java.io.DataOutputStream

// A photo's drawing in a file, a photo editor's own (FilePhotoDrawingRepository) or a whole edit's (PhotoEditFiles):
// the number of strokes, then each one's tool, colour, width, number of point values and those.

internal fun DataOutputStream.writeStrokes(strokes: List<PhotoStroke>) {
    writeInt(strokes.size)
    strokes.forEach { stroke ->
        writeUTF(stroke.tool.name)
        writeInt(stroke.color)
        writeFloat(stroke.width)
        writeInt(stroke.points.size)
        stroke.points.forEach(::writeFloat)
    }
}

/**
 * The strokes [writeStrokes] wrote to a file of [length] bytes; throws an `IOException` or an
 * [IllegalArgumentException] for anything else.
 */
internal fun DataInputStream.readStrokes(length: Long): List<PhotoStroke> {
    val count = readInt()
    require(count in 0..length / Float.SIZE_BYTES) { "Not a stroke count" }
    return List(count) {
        val tool = StrokeTool.valueOf(readUTF())
        val color = readInt()
        val width = readFloat()
        val size = readInt()
        require(size in 0..length / Float.SIZE_BYTES) { "Not a point count" }
        PhotoStroke(tool, color, width, FloatArray(size) { readFloat() })
    }
}
