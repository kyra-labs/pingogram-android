package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.data.di.AccountScoped
import dev.kyralabs.pingogram.core.data.updates.updateRouter
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.domain.repository.SlowModeRepository
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * [SlowModeRepository] on TDLib: `supergroup.is_slow_mode_enabled` says whether a group has slow mode, and
 * `supergroupFullInfo` its delay and the seconds left before the user may send (`slow_mode_delay_expires_in`), which
 * becomes a deadline on [timeSource] the moment it is read. TDLib starts the wait itself when the user's message
 * arrives, so that is not calculated here. It only zeroes the time left for the owner, administrators and members
 * whose boosts lift the limit (`my_boost_count` at least `unrestrict_boost_count`): for them there is no slow mode.
 *
 * TDLib sends no update when the time left changes from one value to another, so the full info is asked again
 * (from TDLib's memory) when collection starts, on [refresh], on `updateSupergroup` and `updateSupergroupFullInfo`,
 * and when the wait ends. Nothing is cached: TDLib keeps the full info.
 */
@AccountScoped
class TdlibSlowModeRepository internal constructor(
    private val client: TdlibClient,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource.WithComparableMarks,
) : SlowModeRepository {
    @Inject
    constructor(
        client: TdlibClient,
        @ApplicationScope scope: CoroutineScope,
    ) : this(client, scope, ElapsedRealtimeTimeSource)

    private val refreshes =
        MutableSharedFlow<Long>(extraBufferCapacity = REFRESH_BUFFER, onBufferOverflow = DROP_OLDEST)

    override fun refresh(chatId: Long) {
        refreshes.tryEmit(chatId)
    }

    override fun slowMode(chatId: Long): Flow<SlowMode?> =
        channelFlow {
            val type = (client.request(TdApi.GetChat(chatId)) as? Outcome.Success)?.value?.type
            val supergroupId = (type as? TdApi.ChatTypeSupergroup)?.takeUnless { it.isChannel }?.supergroupId
            if (supergroupId == null) send(null) else follow(chatId, supergroupId)
        }

    /** Sends the slow mode of supergroup [supergroupId] each time something says it may have changed. */
    private suspend fun ProducerScope<SlowMode?>.follow(
        chatId: Long,
        supergroupId: Long,
    ) {
        val asks = Channel<Unit>(Channel.CONFLATED)
        // Followed before the first request, so a change in between is not missed.
        launch(start = CoroutineStart.UNDISPATCHED) {
            client.updateRouter(scope).updates(UPDATES).collect { update ->
                val id =
                    when (update) {
                        is TdApi.UpdateSupergroup -> update.supergroup.id
                        is TdApi.UpdateSupergroupFullInfo -> update.supergroupId
                        else -> null
                    }
                if (id == supergroupId) asks.trySend(Unit)
            }
        }
        launch { refreshes.filter { it == chatId }.collect { asks.trySend(Unit) } }
        asks.trySend(Unit)
        var waitEnd: Job? = null
        for (ask in asks) {
            val asked = ask(supergroupId) as? Outcome.Success ?: continue
            send(asked.value)
            waitEnd?.cancel()
            waitEnd =
                asked.value?.sendAllowedAt?.let { allowedAt ->
                    launch {
                        delay((-allowedAt.elapsedNow()).coerceAtLeast(MIN_WAIT))
                        asks.trySend(Unit)
                    }
                }
        }
    }

    /** The slow mode of [supergroupId] now; null (a success) without slow mode. */
    private suspend fun ask(supergroupId: Long): Outcome<SlowMode?> =
        when (val group = client.request(TdApi.GetSupergroup(supergroupId))) {
            is Outcome.Failure -> {
                group
            }

            is Outcome.Success -> {
                if (group.value.isSlowModeEnabled && !group.value.status.isAdministrator()) {
                    client.request(TdApi.GetSupergroupFullInfo(supergroupId)).map { it.toSlowMode() }
                } else {
                    Outcome.Success(null)
                }
            }
        }

    private fun TdApi.SupergroupFullInfo.toSlowMode(): SlowMode? {
        // Enough boosts lift the limit; TDLib only zeroes the time left then.
        val isLifted = unrestrictBoostCount in 1..myBoostCount
        if (slowModeDelay <= 0 || isLifted) return null
        val left = slowModeDelayExpiresIn.takeIf { it > 0 }?.seconds
        return SlowMode(slowModeDelay, left?.let { timeSource.markNow() + it })
    }

    private fun TdApi.ChatMemberStatus?.isAdministrator() =
        this is TdApi.ChatMemberStatusCreator || this is TdApi.ChatMemberStatusAdministrator

    private companion object {
        /** Refreshes waiting for their collectors, for the few conversations open at once. */
        const val REFRESH_BUFFER = 8

        val UPDATES = setOf(TdApi.UpdateSupergroup::class, TdApi.UpdateSupergroupFullInfo::class)

        /** TDLib reports a wait about to end as a millisecond left; asked again sooner, it would still be there. */
        val MIN_WAIT = 50.milliseconds
    }
}
