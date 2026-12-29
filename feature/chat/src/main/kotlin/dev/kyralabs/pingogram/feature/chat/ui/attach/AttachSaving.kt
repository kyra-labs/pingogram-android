package dev.kyralabs.pingogram.feature.chat.ui.attach

import android.os.Bundle
import androidx.lifecycle.SavedStateHandle
import androidx.savedstate.read
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.AttachmentThumbnail
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.ui.photoedit.photoEditsRoom
import dev.kyralabs.pingogram.core.ui.photoedit.restoredPhotoEdits
import dev.kyralabs.pingogram.core.ui.photoedit.savePhotoEdits

// The attach preview in a SavedStateHandle, which keeps only Bundle types, for process death (the poll form:
// PollSaving.kt; the checklist form: ChecklistSaving.kt): each attachment as one string of its fields, separated by a
// NUL character, which neither paths nor the cleaned file names of copies hold. Attachments still being prepared are
// not kept: their picker's read grant does not survive. An edited photo keeps its unedited copy and its edit beside it,
// and any photo the edit not applied to it (savePhotoEdits). An edit too long to keep that no file could be written for
// is not kept: the photo stays as it was edited, and editing it again starts from it.

/** Keeps the preview's [kind] and its ready [items], with their edits; nothing for no preview. */
internal fun SavedStateHandle.savePreview(
    kind: AttachmentKind?,
    items: List<PreviewItem>,
) {
    val ready = items.filterIsInstance<PreviewItem.Ready>()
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
    savePhotoEdits(KEY_PREVIEW_EDITS, ready.edits)
    this[KEY_PREVIEW_UNAPPLIED] = BooleanArray(ready.size) { ready[it].run { unapplied != null || isEditLost } }
}

/** How many bytes the edits of these items leave for another whole one in the saved state. */
internal fun List<PreviewItem>.editsRoom(): Int = photoEditsRoom(filterIsInstance<PreviewItem.Ready>().edits)

/** What each item's photo shows edited, then what could not be applied to each. */
private val List<PreviewItem.Ready>.edits: List<SavedPhotoEdit?>
    get() = map { it.edited?.edit } + map { it.unapplied }

/**
 * The preview [savePreview] kept: its kind and ready items, their keys their places in it; null when there was none
 * or nothing is left of it. The unedited copy of a photo whose edit was not kept goes to [discard]; an edit that was
 * neither applied nor kept leaves its mark ([PreviewItem.Ready.isEditLost]).
 */
internal fun SavedStateHandle.restoredPreview(
    discard: (List<Attachment>) -> Unit = {},
): Pair<AttachmentKind, List<PreviewItem.Ready>>? {
    val kind = get<String>(KEY_PREVIEW_KIND)?.let { name -> AttachmentKind.entries.firstOrNull { it.name == name } }
    val saved = get<ArrayList<String>>(KEY_PREVIEW_ITEMS).orEmpty()
    val sources = get<ArrayList<String>>(KEY_PREVIEW_SOURCES).orEmpty()
    val edits = restoredPhotoEdits(KEY_PREVIEW_EDITS, saved.size * 2)
    val held = get<BooleanArray>(KEY_PREVIEW_UNAPPLIED)
    val items =
        saved.mapIndexedNotNull { index, string ->
            val attachment = restoredAttachment(string) ?: return@mapIndexedNotNull null
            val source = sources.getOrNull(index)?.let(::restoredAttachment) as? Attachment.Photo
            val edit = edits.getOrNull(index)
            if (source != null && edit == null) discard(listOf(source))
            // Without the unedited copy it is an edit of, it says nothing.
            val unapplied = edits.getOrNull(saved.size + index).takeIf { source == null || edit != null }
            PreviewItem.Ready(
                key = index.toLong(),
                attachment = attachment,
                edited = source?.let { edit?.let { EditedPhoto(source, it) } },
                unapplied = unapplied,
                isEditLost = unapplied == null && held?.getOrNull(index) == true,
            )
        }
    return if (kind != null && items.isNotEmpty()) kind to items else null
}

/**
 * Deletes the files of the attach menu that [state] names, the saved state of a conversation that will not come back:
 * the preview's copies, the poll's photo and the camera's file, also in the states inside it (its view models', its
 * tabs').
 */
internal fun AttachmentRepository.discardUnsentIn(state: Bundle) {
    val saved =
        listOf(KEY_PREVIEW_ITEMS, KEY_PREVIEW_SOURCES).flatMap { state.getStringArrayList(it).orEmpty() } +
            listOfNotNull(state.getString(KEY_POLL_PHOTO))
    val copies = saved.mapNotNull(::restoredAttachment)
    if (copies.isNotEmpty()) discard(copies)
    state.getString(KEY_CAMERA_FILE)?.let(::discardCameraFile)
    state
        .read { toMap() }
        .values
        .filterIsInstance<Bundle>()
        .forEach(::discardUnsentIn)
}

/** This attachment as one string of its fields; [restoredAttachment] reads it back. */
internal fun Attachment.saved(): String {
    val thumbnail =
        when (this) {
            is Attachment.Video -> thumbnail
            is Attachment.Document -> thumbnail
            is Attachment.Photo -> null
        }
    // An empty path for none.
    val still = listOf(thumbnail?.path.orEmpty(), thumbnail?.width ?: 0, thumbnail?.height ?: 0)
    return when (this) {
        is Attachment.Photo -> {
            listOf(PHOTO, path, size, width, height)
        }

        is Attachment.Video -> {
            listOf(VIDEO, path, size, width, height, duration) + still
        }

        is Attachment.Document -> {
            listOf(DOCUMENT, path, size, fileName, mimeType) + still
        }
    }.joinToString(SEPARATOR)
}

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
                val thumbnail = fields.thumbnail(DOCUMENT_THUMBNAIL)
                Attachment.Document(path, size, fileName, fields.getOrNull(MIME_TYPE).orEmpty(), thumbnail)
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
    return Attachment.Video(path, size, width, height, duration, fields.thumbnail(VIDEO_THUMBNAIL))
}

/** The thumbnail whose three fields start at [index]; null for none, and for a string from before it was saved. */
private fun List<String>.thumbnail(index: Int): AttachmentThumbnail? =
    getOrNull(index)?.takeIf { it.isNotEmpty() }?.let { path ->
        AttachmentThumbnail(path, int(index + 1) ?: 0, int(index + 2) ?: 0)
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
private const val VIDEO_THUMBNAIL = 6
private const val FILE_NAME = 3
private const val MIME_TYPE = 4
private const val DOCUMENT_THUMBNAIL = 5

/** The kind of the open preview ([AttachmentKind.name]), for process death; null for none. */
internal const val KEY_PREVIEW_KIND = "chat.attachKind"

/** The preview's ready attachments ([saved]), for process death. */
internal const val KEY_PREVIEW_ITEMS = "chat.attachItems"

/** The unedited copies of the preview's edited photos ([saved]), by item, empty for the others; for process death. */
internal const val KEY_PREVIEW_SOURCES = "chat.attachSources"

/** The edits of the preview's photos ([savePhotoEdits]), for process death. */
internal const val KEY_PREVIEW_EDITS = "chat.attachEdit"

/** Which of the preview's photos lack their last edit, which may not fit [KEY_PREVIEW_EDITS]; for process death. */
internal const val KEY_PREVIEW_UNAPPLIED = "chat.attachUnapplied"

/** The file the camera app was asked to write a photo or a video into, while it is open; for process death. */
internal const val KEY_CAMERA_FILE = "chat.cameraFile"

/** Whether the camera file is for a video rather than a photo, while the camera app is open; for process death. */
internal const val KEY_CAMERA_VIDEO = "chat.cameraVideo"
