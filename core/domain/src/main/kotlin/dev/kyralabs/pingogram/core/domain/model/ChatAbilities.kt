package dev.kyralabs.pingogram.core.domain.model

/**
 * What the user may do with a whole chat from its conversation's "More options" (`docs/DESIGN_SYSTEM.md` §13.5, "Top
 * bar actions"), from `ChatRepository.abilities`. TDLib reports no change of these, so they are read when asked.
 */
data class ChatAbilities(
    /** The chat itself can be reported (`chat.can_be_reported`). */
    val canBeReported: Boolean,
    /**
     * The chat's history can be deleted for the current user only, keeping the chat in the lists: TDLib's
     * `deleteChatHistory` without `revoke`, which `chat.can_be_deleted_only_for_self` allows.
     */
    val canClearHistory: Boolean,
    /** What deleting the chat would do and allow. */
    val delete: DeleteChatOptions,
)
