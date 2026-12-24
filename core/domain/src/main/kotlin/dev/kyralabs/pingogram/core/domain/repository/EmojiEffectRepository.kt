package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.Sticker
import kotlinx.coroutines.flow.Flow

/**
 * The big animations that a tap on a big emoji (`MessageContent.AnimatedEmoji`) plays over a private chat for both
 * people (`REQUIREMENTS.md` FR-X32). TDLib picks each effect, spaces quick taps and tells the other person by itself.
 */
interface EmojiEffectRepository {
    /**
     * The other person's taps, each as its effect is to play. Events: hot, without replay, so one that came while
     * nobody collected never plays later.
     */
    val taps: Flow<EmojiEffectTap>

    /**
     * The user tapped the big emoji of message [messageId] in chat [chatId]: the effect to play, or null for none. Send
     * every tap at once, but only while its effect would show: the other person sees it too.
     *
     * None is TDLib's 404: the emoji has no effect, the chat is not a private one (a secret chat is not), the message
     * is scheduled, not sent yet or gone, TDLib still loads the effects, or the taps came faster than it plays them.
     */
    suspend fun tap(
        chatId: Long,
        messageId: Long,
    ): Outcome<Sticker?>
}
