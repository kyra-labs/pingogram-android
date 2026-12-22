package dev.kyralabs.pingogram.feature.media.storypost

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.ui.photoedit.photoEditsRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Editing the picked photos of a new story in the photo editor (`docs/adr/0054-photo-editor.md` §4): [open]s it on one
 * of [picks] and applies the edit it hands back ([edited]). A part of [NewStoryViewModel], which runs it in [scope].
 */
internal class StoryPhotoEdits(
    private val savedState: SavedStateHandle,
    private val picks: StoryPicks,
    private val attachments: AttachmentRepository,
    private val scope: CoroutineScope,
    private val onEffect: (NewStoryEffect) -> Unit,
) {
    private val mutableEditing = MutableStateFlow(savedState.get<String>(KEY_EDITING))

    /** The request key of the photo editor opened on a photo, whose result the screen hands over; null for none. */
    val editing: StateFlow<String?> = mutableEditing.asStateFlow()

    /** Opens the editor on the unedited copy of photo [key], from its last edit; not while one is being applied. */
    fun open(key: String) {
        val item = picks.item(key)?.takeUnless { it.isApplying }
        val photo = item?.unedited ?: return
        val requestKey = REQUEST_PREFIX + key
        setEditing(requestKey)
        onEffect(NewStoryEffect.OpenPhotoEditor(photo.path, requestKey, item.unapplied ?: item.edit))
    }

    /**
     * The editor opened with [requestKey] handed back [edit]: applied to the photo's unedited copy as a new photo, in
     * place of the one shown, whose copy is deleted; an edit that changes nothing takes the photo back to its copy. One
     * that cannot be applied is said, the photo as it was and the edit kept for the next opening. Nothing for an editor
     * this story did not open, or a photo removed meanwhile.
     */
    fun edited(
        requestKey: String,
        edit: SavedPhotoEdit,
    ) {
        if (requestKey != mutableEditing.value) return
        setEditing(null)
        val item = picks.item(requestKey.removePrefix(REQUEST_PREFIX))
        val source = item?.unedited ?: return
        when (edit) {
            // What the photo shows already.
            item.edit ?: UNEDITED -> {
                picks.update(item.key) { it.copy(unapplied = null) }
            }

            UNEDITED -> {
                attachments.discard(listOf(item.attachment))
                picks.update(item.key) { PickedItem(source) }
            }

            else -> {
                val room = photoEditsRoom(picks.items.value.flatMap { listOf(it.edit, it.unapplied) })
                picks.update(item.key) { it.copy(unapplied = edit, isApplying = true) }
                scope.launch { apply(source, edit, room) }
            }
        }
    }

    /**
     * Applies [edit] to [source], once it is kept as the saved state can hold it: in a file when it takes more than
     * [room] bytes. A photo removed meanwhile deletes the new one, and says nothing of a failure: removing it deleted
     * the copy being read.
     */
    private suspend fun apply(
        source: Attachment.Photo,
        edit: SavedPhotoEdit,
        room: Int,
    ) {
        val kept = if (edit is SavedPhotoEdit.Whole) attachments.savedEdit(source.path, edit.edit, room) else edit
        picks.update(source.path) { it.copy(unapplied = kept) }
        val result =
            when (val read = attachments.readEdit(kept)) {
                is Outcome.Success -> attachments.edit(source, read.value)
                is Outcome.Failure -> Outcome.Failure(DomainError.PhotoEditFailed)
            }
        val item = picks.item(source.path)
        when (result) {
            is Outcome.Success -> {
                val replaced = if (item == null) result.value else item.attachment.takeIf { it != source }
                replaced?.let { attachments.discard(listOf(it)) }
                picks.update(source.path) { PickedItem(result.value, source, kept) }
            }

            is Outcome.Failure -> {
                if (item != null) onEffect(NewStoryEffect.Failed(result.error))
                picks.update(source.path) { it.copy(isApplying = false) }
            }
        }
    }

    private fun setEditing(requestKey: String?) {
        mutableEditing.value = requestKey
        savedState[KEY_EDITING] = requestKey
    }

    private companion object {
        const val KEY_EDITING = "newStory.editing"

        /** The editor's request key of a photo is this and the path of its unedited copy. */
        const val REQUEST_PREFIX = "story:"

        val UNEDITED = SavedPhotoEdit.Whole(PhotoEdit())
    }
}
