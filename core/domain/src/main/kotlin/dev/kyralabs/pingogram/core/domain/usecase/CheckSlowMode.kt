package dev.kyralabs.pingogram.core.domain.usecase

import dev.kyralabs.pingogram.core.domain.model.SlowModeRefusal
import dev.kyralabs.pingogram.core.domain.model.refusalOf
import dev.kyralabs.pingogram.core.domain.repository.SlowModeRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * The check before something is sent to several chats at once (forwarding, sharing; `REQUIREMENTS.md` FR-C6): which
 * of them a slow mode would refuse, so nothing is sent to anyone. A slow mode that cannot be read within [LIMIT]
 * (offline, a failed request) holds nobody up: Telegram's own refusal then shows on the message.
 */
class CheckSlowMode(
    private val slowModes: SlowModeRepository,
) {
    /** The refusals for [messages] messages (an album is one) sent to each of [chatIds], asked for all at once. */
    suspend fun refusals(
        chatIds: List<Long>,
        messages: Int,
    ): List<SlowModeRefusal> =
        coroutineScope {
            chatIds
                .map { chatId ->
                    async {
                        withTimeoutOrNull(LIMIT) { slowModes.slowMode(chatId).first() }.refusalOf(chatId, messages)
                    }
                }.awaitAll()
                .filterNotNull()
        }

    private companion object {
        /** Short enough that Send never seems stuck. */
        val LIMIT = 1_500.milliseconds
    }
}
