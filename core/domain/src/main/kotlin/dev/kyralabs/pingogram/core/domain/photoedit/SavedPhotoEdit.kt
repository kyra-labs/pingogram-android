package dev.kyralabs.pingogram.core.domain.photoedit

/**
 * A [PhotoEdit] as a saved state keeps it (`docs/adr/0054-photo-editor.md` §3): [Whole], or [InFile] when its lines are
 * too long for one, since every saved state of the app together must stay well under 1 MB.
 */
sealed interface SavedPhotoEdit {
    data class Whole(
        val edit: PhotoEdit,
    ) : SavedPhotoEdit

    /** The edit is in the file at [path], beside the photo it is of. */
    data class InFile(
        val path: String,
    ) : SavedPhotoEdit
}

/** About how many bytes this edit takes in a saved state: its lines, as the rest is always small. */
val PhotoEdit.savedSize: Int get() = strokes.sumOf { it.points.size * Float.SIZE_BYTES + STROKE_BYTES }

/** A line's tool, colour, width and number of points. */
private const val STROKE_BYTES = 4 * Int.SIZE_BYTES
