package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.savedSize

// The attach preview in a SavedStateHandle, which keeps only Bundle types, for process death (the poll form:
// PollSaving.kt; the checklist form: ChecklistSaving.kt): each attachment as one string of its fields, separated by a
// NUL character, which neither paths nor the cleaned file names of copies hold. Attachments still being prepared are
// not kept: their picker's read grant does not survive. An edited photo keeps its unedited copy and its edit beside it,
// and any photo the edit not applied to it: whole (SavedEdits) as long as the edits take at most EDITS_ROOM bytes in
// all, past that by the path of their file (SavedPhotoEdit.InFile). An edit no file could be written for is not kept:
// the photo stays as it was edited, and editing it again starts from it.

/** Keeps the preview's [kind] and its ready [items], with their edits; nothing for no preview. */
internal fun SavedStateHandle.savePreview(
    kind: AttachmentKind?,
    items: List<PreviewItem>,
) {
    val ready = items.filterIsInstance<PreviewItem.Ready>()
    val edits = ready.map { it.edited?.edit } + ready.map { it.unapplied }
    var room = EDITS_ROOM
    val whole =
        edits.map { saved ->
            val edit = (saved as? SavedPhotoEdit.Whole)?.edit?.takeIf { it.savedSize <= room }
            edit?.also { room -= it.savedSize }
        }
    this[KEY_PREVIEW_KIND] = kind?.name
    this[KEY_PREVIEW_ITEMS] = ready.mapTo(ArrayList()) { it.attachment.saved() }
    // Every unedited copy, so that one whose edit is not kept can be deleted once restored.
    this[KEY_PREVIEW_SOURCES] =
        ready.mapTo(ArrayList()) {
            it.edited
                ?.source
                ?.saved()
                .orEmpty()
        }
    this[KEY_PREVIEW_EDIT_FILES] = edits.mapTo(ArrayList()) { (it as? SavedPhotoEdit.InFile)?.path.orEmpty() }
    val saved = SavedEdits.of(whole)
    this[KEY_PREVIEW_EDIT_INTS] = saved.ints
    this[KEY_PREVIEW_EDIT_FLOATS] = saved.floats
}

/** How many bytes the edits of these items leave of [EDITS_ROOM], those in files taking none. */
internal fun List<PreviewItem>.editsRoom(): Int =
    EDITS_ROOM -
        filterIsInstance<PreviewItem.Ready>()
            .flatMap { listOf(it.edited?.edit, it.unapplied) }
            .sumOf { (it as? SavedPhotoEdit.Whole)?.edit?.savedSize ?: 0 }

/**
 * The preview [savePreview] kept: its kind and ready items, their keys their places in it; null when there was none
 * or nothing is left of it. The unedited copy of a photo whose edit was not kept goes to [discard].
 */
internal fun SavedStateHandle.restoredPreview(
    discard: (List<Attachment>) -> Unit = {},
): Pair<AttachmentKind, List<PreviewItem.Ready>>? {
    val kind = get<String>(KEY_PREVIEW_KIND)?.let { name -> AttachmentKind.entries.firstOrNull { it.name == name } }
    val saved = get<ArrayList<String>>(KEY_PREVIEW_ITEMS).orEmpty()
    val sources = get<ArrayList<String>>(KEY_PREVIEW_SOURCES).orEmpty()
    val ints = get<IntArray>(KEY_PREVIEW_EDIT_INTS)
    val floats = get<FloatArray>(KEY_PREVIEW_EDIT_FLOATS)
    val whole = if (ints != null && floats != null) SavedEdits(ints, floats).read(saved.size * 2) else emptyList()
    val files = get<ArrayList<String>>(KEY_PREVIEW_EDIT_FILES).orEmpty()
    val edits =
        List(saved.size * 2) { index ->
            val file = files.getOrNull(index)?.ifEmpty { null }
            file?.let(SavedPhotoEdit::InFile) ?: whole.getOrNull(index)?.let(SavedPhotoEdit::Whole)
        }
    val items =
        saved.mapIndexedNotNull { index, string ->
            val attachment = restoredAttachment(string) ?: return@mapIndexedNotNull null
            val source = sources.getOrNull(index)?.let(::restoredAttachment) as? Attachment.Photo
            val edit = edits.getOrNull(index)
            if (source != null && edit == null) discard(listOf(source))
            PreviewItem.Ready(
                key = index.toLong(),
                attachment = attachment,
                edited = source?.let { edit?.let { EditedPhoto(source, it) } },
                // Without the unedited copy it is an edit of, it says nothing.
                unapplied = edits.getOrNull(saved.size + index).takeIf { source == null || edit != null },
            )
        }
    return if (kind != null && items.isNotEmpty()) kind to items else null
}

/** This attachment as one string of its fields; [restoredAttachment] reads it back. */
internal fun Attachment.saved(): String =
    when (this) {
        is Attachment.Photo -> {
            listOf(PHOTO, path, size, width, height)
        }

        is Attachment.Video -> {
            val still = thumbnail
            listOf(VIDEO, path, size, width, height, duration) +
                listOf(still?.path.orEmpty(), still?.width ?: 0, still?.height ?: 0)
        }

        is Attachment.Document -> {
            listOf(DOCUMENT, path, size, fileName, mimeType)
        }
    }.joinToString(SEPARATOR)

/** The attachment that [Attachment.saved] wrote as [saved]; null for a string it cannot read. */
internal fun restoredAttachment(saved: String): Attachment? {
    val fields = saved.split(SEPARATOR)
    val path = fields.getOrNull(1)?.takeIf { it.isNotEmpty() }
    val size = fields.getOrNull(2)?.toLongOrNull()
    if (path == null || size == null) return null
    return when (fields[0]) {
        PHOTO -> {
            restoredPhoto(fields, path, size)
        }

        VIDEO -> {
            restoredVideo(fields, path, size)
        }

        DOCUMENT -> {
            fields.getOrNull(FILE_NAME)?.let { fileName ->
                Attachment.Document(path, size, fileName, fields.getOrNull(MIME_TYPE).orEmpty())
            }
        }

        else -> {
            null
        }
    }
}

private fun restoredPhoto(
    fields: List<String>,
    path: String,
    size: Long,
): Attachment.Photo? {
    val width = fields.int(WIDTH)
    val height = fields.int(HEIGHT)
    return if (width != null && height != null) Attachment.Photo(path, size, width, height) else null
}

private fun restoredVideo(
    fields: List<String>,
    path: String,
    size: Long,
): Attachment.Video? {
    val width = fields.int(WIDTH)
    val height = fields.int(HEIGHT)
    val duration = fields.int(DURATION)
    if (width == null || height == null || duration == null) return null
    val still =
        fields.getOrNull(THUMBNAIL_PATH)?.takeIf { it.isNotEmpty() }?.let { stillPath ->
            AttachmentThumbnail(stillPath, fields.int(THUMBNAIL_WIDTH) ?: 0, fields.int(THUMBNAIL_HEIGHT) ?: 0)
        }
    return Attachment.Video(path, size, width, height, duration, still)
}

private fun List<String>.int(index: Int): Int? = getOrNull(index)?.toIntOrNull()

private const val SEPARATOR = "\u0000"
private const val PHOTO = "photo"
private const val VIDEO = "video"
private const val DOCUMENT = "document"

// Field positions after the kind, the path and the size.
private const val WIDTH = 3
private const val HEIGHT = 4
private const val DURATION = 5
private const val THUMBNAIL_PATH = 6
private const val THUMBNAIL_WIDTH = 7
private const val THUMBNAIL_HEIGHT = 8
private const val FILE_NAME = 3
private const val MIME_TYPE = 4

/** The kind of the open preview ([AttachmentKind.name]), for process death; null for none. */
internal const val KEY_PREVIEW_KIND = "chat.attachKind"

/** The preview's ready attachments ([saved]), for process death. */
internal const val KEY_PREVIEW_ITEMS = "chat.attachItems"

/** The unedited copies of the preview's edited photos ([saved]), by item, empty for the others; for process death. */
internal const val KEY_PREVIEW_SOURCES = "chat.attachSources"

/** The edits of the preview's edited photos ([SavedEdits]), by item, for process death. */
internal const val KEY_PREVIEW_EDIT_INTS = "chat.attachEditInts"
internal const val KEY_PREVIEW_EDIT_FLOATS = "chat.attachEditFloats"
internal const val KEY_PREVIEW_EDIT_FILES = "chat.attachEditFiles"

/** How many bytes the preview's whole edits may take in its saved state, all photos together. */
internal const val EDITS_ROOM = 16 * 1024

/** The file the camera app was asked to write a photo into, while it is open; for process death. */
internal const val KEY_CAMERA_FILE = "chat.cameraFile"
