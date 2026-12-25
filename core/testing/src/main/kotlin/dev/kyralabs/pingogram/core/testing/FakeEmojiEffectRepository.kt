package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.repository.EmojiEffectRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * [EmojiEffectRepository] in memory: [answer] answers each of the user's taps, none has an effect at first, and
 * [tapped] records them; [tapByOther] plays the other person's, which reaches only who collects [taps] then.
 */
class FakeEmojiEffectRepository : EmojiEffectRepository {
    /** The answer to a tap on the message with this id; it may suspend, as TDLib spaces quick taps. */
    var answer: suspend (messageId: Long) -> Outcome<Sticker?> = { Outcome.Success(null) }

    /** The user's taps, as (chat id, message id), in order. */
    val tapped = mutableListOf<Pair<Long, Long>>()

    private val events = MutableSharedFlow<EmojiEffectTap>(extraBufferCapacity = 16)

    override val taps: Flow<EmojiEffectTap> = events

    override suspend fun tap(
        chatId: Long,
        messageId: Long,
    ): Outcome<Sticker?> {
        tapped += chatId to messageId
        return answer(messageId)
    }

    /** The other person tapped a big emoji. */
    fun tapByOther(tap: EmojiEffectTap) {
        check(events.tryEmit(tap)) { "Too many taps not collected yet" }
    }
}
