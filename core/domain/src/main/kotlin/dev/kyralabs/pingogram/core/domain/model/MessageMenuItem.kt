package dev.kyralabs.pingogram.core.domain.model

/**
 * What the user can switch off in a message's menu (Settings → Chats → "Message menu", `REQUIREMENTS.md` FR-C6), in the
 * menu's order; what is switched off is under "More" there. Replying, deleting, sending again and what only polls and
 * stickers offer have no switch.
 */
enum class MessageMenuItem {
    /** The quick reactions above the message, and the button that opens the others. */
    Reactions,

    /** Who saw the message, and who reacted to it. */
    SeenBy,

    ReplyElsewhere,
    RemindMe,
    Copy,

    /** Translating its text, and showing the original again. */
    Translate,

    /** Summarizing its text, and showing the full text again. */
    Summarize,

    AddToCalendar,
    OpenInMaps,
    Listen,

    /** Copying its link, also the one to it in its topic or thread. */
    CopyLink,

    Forward,
    Edit,

    /** Pinning it, for everyone or for the user alone, and unpinning it. */
    Pin,

    Bookmark,
    SaveToDownloads,
    Select,
    Report,
}
