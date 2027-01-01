package dev.kyralabs.pingogram.feature.media.storypost

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A photo or video picked for a new story: [attachment] is what is posted. A photo edited in the photo editor
 * (`docs/adr/0054-photo-editor.md`) is its [edit] applied to [source], its unedited copy, which is kept so that editing
 * again starts from it. An edit handed back is [unapplied] while it is being applied ([isApplying]), and stays so when
 * that failed ([editFailed]): editing again starts from it then, unless a process death lost it (`NewStorySaving.kt`).
 */
internal data class PickedItem(
    val attachment: Attachment,
    val source: Attachment.Photo? = null,
    val edit: SavedPhotoEdit? = null,
    val unapplied: SavedPhotoEdit? = null,
    val isApplying: Boolean = false,
    val editFailed: Boolean = false,
) {
    /** Whether the photo does not show the last edit made to it: the story waits. */
    val isUnapplied: Boolean get() = isApplying || editFailed

    /** The path of the copy it was picked as, which editing keeps. */
    val key: String get() = (source ?: attachment).path

    /** The photo the editor opens on; null for a video. */
    val unedited: Attachment.Photo? get() = source ?: attachment as? Attachment.Photo

    val copies: List<Attachment> get() = listOfNotNull(attachment, source)
}

/**
 * The picked photos and videos of a new story, in their order, and the one shown: kept in [savedState] for process
 * death, their copies deleted through [attachments] as they are removed or [discardAll]ed. [NewStoryViewModel]'s list.
 */
internal class StoryPicks(
    private val savedState: SavedStateHandle,
    private val attachments: AttachmentRepository,
) {
    private val mutableItems = MutableStateFlow(savedState.restoredItems(attachments::discard))
    private val mutableSelected = MutableStateFlow(savedState.restoredSelected())

    val items: StateFlow<List<PickedItem>> = mutableItems.asStateFlow()
    val selected: StateFlow<String?> = mutableSelected.asStateFlow()

    /** Whether the story waits for a photo's edit: being applied, or one that could not be. */
    val areHeld: Boolean get() = mutableItems.value.any { it.isUnapplied }

    /** Adds [attachment] at the end and shows it. */
    fun add(attachment: Attachment) = set(mutableItems.value + PickedItem(attachment), attachment.path)

    fun item(key: String): PickedItem? = mutableItems.value.firstOrNull { it.key == key }

    /** Puts [change] of item [key] in its place, if it is still there. */
    fun update(
        key: String,
        change: (PickedItem) -> PickedItem,
    ) = set(mutableItems.value.map { if (it.key == key) change(it) else it }, mutableSelected.value)

    /** Shows item [key]. */
    fun select(key: String) {
        if (item(key) != null) set(mutableItems.value, key)
    }

    /** Removes item [key], deleting its copies; the item after it shows if it was shown, else the one before. */
    fun remove(key: String) {
        val list = mutableItems.value
        val removed = item(key) ?: return
        attachments.discard(removed.copies)
        val index = list.indexOf(removed)
        val rest = list - removed
        val selected =
            mutableSelected.value.takeIf { it != key } ?: rest.getOrNull(index.coerceAtMost(rest.lastIndex))?.key
        set(rest, selected)
    }

    /**
     * Drops the items whose copy is gone, as of a story left for longer than copies are kept; whether there were any.
     * An edited photo goes with its unedited copy, which editing again starts from.
     */
    suspend fun dropMissing(): Boolean {
        val missing = attachments.missing(mutableItems.value.flatMap { it.copies }).toSet()
        val dropped = mutableItems.value.filter { item -> item.copies.any { it in missing } }
        dropped.forEach { remove(it.key) }
        return dropped.isNotEmpty()
    }

    /** Moves item [key] to position [to]. */
    fun move(
        key: String,
        to: Int,
    ) {
        val list = mutableItems.value
        val from = list.indexOfFirst { it.key == key }
        if (from < 0 || to !in list.indices || from == to) return
        set(list.toMutableList().apply { add(to, removeAt(from)) }, mutableSelected.value)
    }

    /** Deletes every copy, and the camera's file if the camera app is open, and empties the list. */
    fun discardAll() {
        if (mutableItems.value.isNotEmpty()) attachments.discard(mutableItems.value.flatMap { it.copies })
        savedState.cameraFile?.let(attachments::discardCameraFile)
        savedState.cameraFile = null
        set(emptyList(), null)
    }

    /** Deletes the unedited copies of the edited photos, whose edited ones were posted. */
    fun discardUnedited() {
        val unedited = mutableItems.value.mapNotNull { it.source }
        if (unedited.isNotEmpty()) attachments.discard(unedited)
    }

    private fun set(
        list: List<PickedItem>,
        selected: String?,
    ) {
        mutableItems.value = list
        mutableSelected.value = selected?.takeIf { key -> list.any { it.key == key } }
        savedState.saveItems(list, mutableSelected.value)
    }
}

/** The screen's state of [items], the shown one [selected] and [preparing] still being copied. */
internal fun uiStateOf(
    items: List<PickedItem>,
    selected: String?,
    preparing: Int,
): NewStoryUiState =
    NewStoryUiState(
        items = items.mapNotNull(::pickOf).toImmutableList(),
        selected = selected,
        preparing = preparing,
    )

private fun pickOf(item: PickedItem): StoryPick? =
    when (val attachment = item.attachment) {
        is Attachment.Photo -> {
            StoryPick(
                item.key,
                attachment.path,
                isVideo = false,
                isEdited = item.edit != null,
                isApplying = item.isApplying,
                editFailed = item.editFailed,
            )
        }

        is Attachment.Video -> {
            StoryPick(item.key, attachment.thumbnail?.path, isVideo = true, attachment.duration)
        }

        is Attachment.Document -> {
            null
        }
    }
