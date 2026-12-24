package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.mapper.toSticker
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.data.updates.updatesOf
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.repository.EmojiEffectRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import org.drinkless.tdlib.TdApi
import javax.inject.Inject

/**
 * [EmojiEffectRepository] on TDLib's `clickAnimatedEmojiMessage` and `updateAnimatedEmojiMessageClicked`. Nothing is
 * cached, so it is no `TdlibUpdateCache`: an update reaches only who collects [taps] as it comes.
 */
@AccountScoped
class TdlibEmojiEffectRepository
    @Inject
    constructor(
        private val client: TdlibClient,
        @ApplicationScope scope: CoroutineScope,
    ) : EmojiEffectRepository {
        override val taps: Flow<EmojiEffectTap> =
            client
                .updateRouter(scope)
                .updatesOf<TdApi.UpdateAnimatedEmojiMessageClicked>()
                .mapNotNull { update ->
                    update.sticker?.toSticker()?.let { EmojiEffectTap(update.chatId, update.messageId, it) }
                }

        override suspend fun tap(
            chatId: Long,
            messageId: Long,
        ): Outcome<Sticker?> =
            when (val effect = client.request(TdApi.ClickAnimatedEmojiMessage(chatId, messageId))) {
                is Outcome.Success -> Outcome.Success(effect.value.toSticker())

                // "Returns … a 404 error if usual animation needs to be played" (td_api.tl).
                is Outcome.Failure -> if (effect.error == DomainError.NotFound) Outcome.Success(null) else effect
            }
    }
