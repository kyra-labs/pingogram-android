package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.UserType
import dev.kyralabs.pingogram.core.domain.photoedit.SavedPhotoEdit
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * What the composer's attach menu offers (`REQUIREMENTS.md` FR-C5), in its order. The recent photos would need media
 * permissions the app does not ask for (`REQUIREMENTS.md` §7): the Photo Picker serves instead.
 */
enum class AttachOption {
    /** Photos and videos from the system's Photo Picker, sent as photos and videos (an album). */
    Gallery,

    /** A photo from the camera app. */
    Camera,

    /** A video recorded with the camera app. */
    Video,

    /** Any files from the system's document picker, sent as documents. */
    File,

    /** The device's location, found and sent in a sheet of its own (`location/ShareLocationSheet`). */
    Location,

    /** A phone number from the system's contact picker. */
    Contact,

    /** A poll or quiz, created in a form. */
    Poll,

    /** A checklist, created in a form; Telegram Premium subscribers only (td_api.tl `premiumFeatureChecklists`). */
    Checklist,
}

/**
 * The attach options of [chat], for a user who may write in it: everything everywhere, but polls only where Telegram
 * takes them (td/telegram/MessageContent.cpp, can_send_message_content): groups and channels, chats with bots and the
 * user's Saved Messages, never secret chats; and checklists only for Telegram Premium subscribers ([isPremium],
 * td_api.tl `premiumFeatureChecklists`), in every chat but secret chats, never offered to anyone else. [user] is the
 * other user of a private chat (null while unknown), and [myUserId] the current user's (null while unknown).
 */
internal fun attachOptions(
    chat: Chat,
    user: User?,
    myUserId: Long?,
    isPremium: Boolean = false,
): ImmutableList<AttachOption> {
    val canSendPolls =
        when (val type = chat.type) {
            is ChatType.BasicGroup, is ChatType.Supergroup -> true
            is ChatType.Private -> user?.type == UserType.Bot || (myUserId != null && type.userId == myUserId)
            is ChatType.Secret -> false
        }
    val canSendChecklists = isPremium && chat.type !is ChatType.Secret
    return AttachOption.entries
        .filter {
            when (it) {
                AttachOption.Poll -> canSendPolls
                AttachOption.Checklist -> canSendChecklists
                else -> true
            }
        }.toImmutableList()
}

/** Whether [chat] is a channel, where polls are always anonymous (td_api.tl `inputMessagePoll.is_anonymous`). */
internal val Chat.isChannel: Boolean get() = (type as? ChatType.Supergroup)?.isChannel == true

/**
 * The picked photos, videos or files before they are sent (`REQUIREMENTS.md` FR-C5): from the gallery and the camera
 * ([AttachmentKind.Media]) or from the file picker ([AttachmentKind.Document]), each being prepared or ready, in the
 * order they were picked. They go out once all are ready; [canSchedule] whether the send menu offers scheduling. A
 * [isReplacement] preview holds the one item that replaces the media of the message being edited (FR-C6): no caption
 * of its own, "Replace" in place of sending.
 */
@Immutable
data class AttachPreview(
    val kind: AttachmentKind,
    val items: ImmutableList<PreviewItem>,
    val canSchedule: Boolean = true,
    /** Picked photos or videos may go without compression ([original]): some came from the gallery. */
    val offersOriginal: Boolean = false,
    /** They go without compression: as files, at their size, their metadata removed. */
    val original: Boolean = false,
    val isReplacement: Boolean = false,
    /**
     * The request key of the photo editor opened on one of the photos (`docs/adr/0054-photo-editor.md` §3), whose
     * result the conversation hands back ([dev.kyralabs.pingogram.feature.chat.ui.ChatEvent.PhotoEdited]); null when
     * none is open.
     */
    val editing: String? = null,
) {
    /** Every item is ready to send. */
    val isReady: Boolean get() = items.isNotEmpty() && items.none { it.holdsSending }

    /** A photo's edit could not be applied, which holds the preview until it is, or the user undoes it. */
    val hasFailedEdit: Boolean get() = items.any { (it as? PreviewItem.Ready)?.editFailed == true }

    /** The attachments ready to send, in their order. */
    val attachments: List<Attachment> get() = items.mapNotNull { (it as? PreviewItem.Ready)?.attachment }
}

/** One picked file in the [AttachPreview], by a [key] that stays while the preview lives. */
@Immutable
sealed interface PreviewItem {
    val key: Long

    /** Being copied and prepared. */
    data class Preparing(
        override val key: Long,
    ) : PreviewItem

    /**
     * Ready to send as [attachment]: a photo [edited] in the photo editor is that edit applied to its unedited copy,
     * which is kept so that editing again starts from it. An edit handed back is [unapplied] while it is being applied
     * ([isApplying]), and stays so when that failed ([editFailed]): editing again starts from it then, or anew where
     * the process died and it could not be kept ([isEditLost]). Both hold the preview, so no photo goes without the
     * edit the user made.
     */
    data class Ready(
        override val key: Long,
        val attachment: Attachment,
        val edited: EditedPhoto? = null,
        val isApplying: Boolean = false,
        val unapplied: SavedPhotoEdit? = null,
        val isEditLost: Boolean = false,
    ) : PreviewItem {
        /** The photo the editor opens on: the unedited copy; null for what is not a photo. */
        val unedited: Attachment.Photo? get() = edited?.source ?: attachment as? Attachment.Photo

        /** The edit the editor opens with: the last one handed back; null for a photo never edited. */
        val lastEdit: SavedPhotoEdit? get() = unapplied ?: edited?.edit

        /** Whether the last edit handed back could not be applied, so that the photo shows as it was before it. */
        val editFailed: Boolean get() = (unapplied != null || isEditLost) && !isApplying
    }
}

/** Whether this item is being worked on: being prepared, or an edit being applied to it. */
internal val PreviewItem.isBusy: Boolean
    get() = this is PreviewItem.Preparing || (this as? PreviewItem.Ready)?.isApplying == true

/** Whether this item cannot be sent yet: [isBusy], or a photo without the edit made to it. */
internal val PreviewItem.holdsSending: Boolean
    get() = isBusy || (this as? PreviewItem.Ready)?.editFailed == true

/** A photo of the preview edited in the photo editor: its unedited copy, [source], and the [edit] applied to it. */
@Immutable
data class EditedPhoto(
    val source: Attachment.Photo,
    val edit: SavedPhotoEdit,
)

/**
 * The form of a new poll, while it is open (`REQUIREMENTS.md` FR-C5); what it holds is the view model's `PollEditor`.
 * In a channel ([isChannel]) polls are always anonymous; [canSchedule] whether the send menu offers scheduling.
 */
@Immutable
data class PollSheet(
    val isChannel: Boolean = false,
    val canSchedule: Boolean = true,
)

/**
 * The upload of a message being sent from this device: [progress] from 0 to 1, or null while TDLib has not started it
 * or not told its size.
 */
@Immutable
data class MessageUpload(
    val progress: Float?,
)
