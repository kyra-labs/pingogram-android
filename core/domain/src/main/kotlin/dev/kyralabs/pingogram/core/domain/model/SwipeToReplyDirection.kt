package dev.kyralabs.pingogram.core.domain.model

/**
 * Which way a message is swiped to reply to it (Settings → Chats → "Swipe to reply", `REQUIREMENTS.md` FR-X33), as the
 * layout runs: toward the end is to the right, and to the left in right-to-left layouts.
 */
enum class SwipeToReplyDirection {
    TowardEnd,
    TowardStart,

    /** Messages are not swiped. */
    Off,
}
