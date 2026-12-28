package dev.kyralabs.pingogram.core.domain.model

/** Where a message's actions open (Settings → Chats → "Message menu", `REQUIREMENTS.md` FR-C6). */
enum class MessageMenuStyle {
    /** In a menu beside the message, which stands out from the blurred chat. */
    NextToMessage,

    /** In a sheet from the bottom, which the message stays in view above. */
    FromBottom,
}
