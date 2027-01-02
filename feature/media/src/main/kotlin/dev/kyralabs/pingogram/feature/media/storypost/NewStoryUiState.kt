package dev.kyralabs.pingogram.feature.media.storypost

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The most photos and videos a story post takes (`docs/adr/0036-posting-stories.md`). */
internal const val MAX_STORY_ITEMS = 10

/**
 * The photos and videos picked for a new story (board 10a, `docs/DESIGN_SYSTEM.md` §6 "New story"), in the order they
 * will be posted; [selected] is the key of the one the large preview shows, and [preparing] counts those still being
 * copied, shown after them.
 */
@Immutable
internal data class NewStoryUiState(
    val items: ImmutableList<StoryPick> = persistentListOf(),
    val selected: String? = null,
    val preparing: Int = 0,
    val step: NewStoryStep = NewStoryStep.Pick,
    /**
     * The request key of the photo editor opened on one of the photos (`docs/adr/0054-photo-editor.md` §3), whose
     * result the screen hands over ([NewStoryEvent.PhotoEdited]); null when none is open.
     */
    val editing: String? = null,
) {
    /** How many more items the post takes. */
    val remaining: Int get() = (MAX_STORY_ITEMS - items.size - preparing).coerceAtLeast(0)

    /** Whether a photo waits for an edit that could not be applied to it: the story would go without it. */
    val hasFailedEdit: Boolean get() = items.any { it.editFailed }

    val canGoNext: Boolean
        get() = items.isNotEmpty() && preparing == 0 && items.none { it.isApplying } && !hasFailedEdit

    /** The item the large preview shows: the selected one, else the first. */
    val shown: StoryPick? get() = items.firstOrNull { it.key == selected } ?: items.firstOrNull()
}

/** The screen's two steps: picking the items (board 10a), then composing the story (board 10b). */
internal enum class NewStoryStep { Pick, Compose }

/**
 * One picked item: a photo, or a video of [durationSeconds]. [image] is what shows for it, the photo itself or the
 * video's still (null without one); [key] is the path of the copy it was picked as, unique while it is picked. A photo
 * [isEdited] once an edit made in the photo editor shows on it, [isApplying] while one is being applied to it, and
 * [editFailed] once one could not be, until it is applied or undone.
 */
@Immutable
internal data class StoryPick(
    val key: String,
    val image: String?,
    val isVideo: Boolean,
    val durationSeconds: Int = 0,
    val isEdited: Boolean = false,
    val isApplying: Boolean = false,
    val editFailed: Boolean = false,
) {
    /** A photo, none of whose edits is being applied: the editor would open on what is about to change. */
    val canBeEdited: Boolean get() = !isVideo && !isApplying
}

/** What the user does on the picking screen. */
internal sealed interface NewStoryEvent {
    /** The screen shows, for the first time or again. */
    data object Started : NewStoryEvent

    /** The photo picker returned [uris], in the order picked; none when it was cancelled. */
    data class Picked(
        val uris: List<String>,
    ) : NewStoryEvent

    /** "Add more": the photo picker again, for the places left. */
    data object AddMore : NewStoryEvent

    data object TakePhoto : NewStoryEvent

    /** The camera app returned, with a photo if [taken]. */
    data class PhotoTaken(
        val taken: Boolean,
    ) : NewStoryEvent

    data class Select(
        val key: String,
    ) : NewStoryEvent

    data class Remove(
        val key: String,
    ) : NewStoryEvent

    /** Moves item [key] to position [to]. */
    data class Move(
        val key: String,
        val to: Int,
    ) : NewStoryEvent

    /** "Edit": photo [key] in the photo editor. */
    data class Edit(
        val key: String,
    ) : NewStoryEvent

    /** The photo editor opened with [requestKey] handed back [edit]. */
    data class PhotoEdited(
        val requestKey: String,
        val edit: SavedPhotoEdit,
    ) : NewStoryEvent

    /** On to composing the story. */
    data object Next : NewStoryEvent

    /** Back from composing to picking. */
    data object Back : NewStoryEvent

    data class SetAudience(
        val audience: StoryAudience,
    ) : NewStoryEvent

    /** The story is for these people alone, picked in "Selected people". */
    data class SetSelected(
        val userIds: List<Long>,
    ) : NewStoryEvent

    data object Post : NewStoryEvent

    data object Close : NewStoryEvent
}

/** What the screen does once. */
internal sealed interface NewStoryEffect {
    /** Opens Android's photo picker for at most [max] photos and videos. */
    data class OpenPicker(
        val max: Int,
    ) : NewStoryEffect

    /** Opens the camera app to take a photo into the file at [path]. */
    data class LaunchCamera(
        val path: String,
    ) : NewStoryEffect

    /** Opens the photo editor on the photo at [path], from [previous], its last edit, if it has one. */
    data class OpenPhotoEditor(
        val path: String,
        val requestKey: String,
        val previous: SavedPhotoEdit?,
    ) : NewStoryEffect

    data class Failed(
        val error: DomainError,
    ) : NewStoryEffect

    /** A picked file is no photo or video Android can read, and cannot go into a story. */
    data object NotPostable : NewStoryEffect

    /** TDLib took the stories, which it now uploads: the screen closes. */
    data object Posted : NewStoryEffect

    data object Close : NewStoryEffect
}
