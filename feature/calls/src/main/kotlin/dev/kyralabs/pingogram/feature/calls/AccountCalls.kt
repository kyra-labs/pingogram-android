package dev.kyralabs.pingogram.feature.calls

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Call
import dev.kyralabs.pingogram.core.domain.model.CallProblem
import dev.kyralabs.pingogram.core.domain.model.CallProtocol
import dev.kyralabs.pingogram.core.domain.model.CallSignalingData
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.CallRepository
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlin.time.Duration

/**
 * The call ids of [AllAccountsCallRepository] (`docs/adr/0031-multiple-accounts.md`): each account's TDLib counts its
 * calls on its own, so an id carries its account's slot above TDLib's id ([of], [slotOf], [tdlibId]). The first
 * account's ids are TDLib's, as before there were several accounts.
 */
internal object CallIds {
    /** TDLib's call ids stay far below this: it counts the calls of one session from 1. */
    private const val SLOT_STRIDE = 1 shl 24

    fun of(
        slot: Int,
        tdlibId: Int,
    ): Int = slot * SLOT_STRIDE + tdlibId

    fun slotOf(callId: Int): Int = callId / SLOT_STRIDE

    fun tdlibId(callId: Int): Int = callId % SLOT_STRIDE

    /** The demo's calls (`docs/adr/0034-demo-mode-for-store-review.md`): above every account's slot. */
    const val DEMO_SLOT = 64
}

/**
 * The account a call belongs to: the one its id names ([CallIds]), and before Telegram created an outgoing call the
 * one shown when the user started it. Null for the demo's calls, whose people are the shown graph's (the demo's).
 */
internal val ActiveCall.slot: Int? get() = if (callId != null) accountSlot(callId) else startedSlot

/** The account a new call goes out from: the one the screens show as the user starts it. */
internal fun interface StartingAccount {
    /** Its slot; null while the demo shows. */
    fun slot(): Int?
}

internal class ShownStartingAccount
    @Inject
    constructor(
        private val graphs: AccountGraphs,
        private val demo: DemoRepository,
    ) : StartingAccount {
        override fun slot(): Int? = if (demo.isDemo.value) null else graphs.activeSlot.value
    }

/** The slot of the account call [callId] belongs to; null without a call id yet, and for the demo's calls. */
internal fun accountSlot(callId: Int?): Int? = callId?.let(CallIds::slotOf)?.takeUnless { it == CallIds.DEMO_SLOT }

/** Every account's calls as one [CallRepository] ([AllAccountsCallRepository]), which [CallManager] runs. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class AllAccounts

/**
 * The one-to-one calls of every account on the device (`docs/adr/0031-multiple-accounts.md`), as one
 * [CallRepository]: each account's calls and signaling data with ids that carry its slot ([CallIds]), so a call to an
 * account in the background rings as one to the shown account does, and each action goes to the call's own account.
 * New calls go out from the shown account, whose screens start them. One call at a time across them all, as before
 * ([CallManager], [CallLine]). While the demo shows, its calls alone ([CallIds.DEMO_SLOT]): the shown graph's
 * repository, the demo's (`docs/adr/0034-demo-mode-for-store-review.md`).
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
@Suppress("TooManyFunctions") // CallRepository's, and the demo's calls beside the accounts'.
internal class AllAccountsCallRepository
    @Inject
    constructor(
        private val graphs: AccountGraphs,
        private val demo: DemoRepository,
        // The shown graph's, which is the demo's while the demo shows; a provider, as it changes with the demo.
        private val shown: Provider<CallRepository>,
    ) : CallRepository {
        override val calls: Flow<ImmutableMap<Int, Call>> =
            demo.isDemo.flatMapLatest { isDemo -> if (isDemo) demoCalls() else accountCalls() }

        private fun demoCalls(): Flow<ImmutableMap<Int, Call>> =
            shown.get().calls.map { calls ->
                calls.values
                    .map { call -> call.copy(id = CallIds.of(CallIds.DEMO_SLOT, call.id)) }
                    .associateBy { it.id }
                    .toImmutableMap()
            }

        private fun accountCalls(): Flow<ImmutableMap<Int, Call>> =
            graphs.accounts.flatMapLatest { accounts ->
                if (accounts.isEmpty()) return@flatMapLatest flowOf(persistentMapOf())
                combine(
                    accounts.map { account ->
                        account.repositories.callRepository().calls.map { calls ->
                            calls.values.map { call -> call.copy(id = CallIds.of(account.slot, call.id)) }
                        }
                    },
                ) { lists -> lists.flatMap { it }.associateBy { it.id }.toImmutableMap() }
            }

        override fun call(id: Int): Flow<Call?> =
            repository(id)
                ?.call(CallIds.tdlibId(id))
                ?.map { call -> call?.copy(id = id) }
                ?.distinctUntilChanged() ?: flowOf(null)

        override val signalingData: Flow<CallSignalingData> =
            demo.isDemo.flatMapLatest { isDemo ->
                if (isDemo) {
                    shown.get().signalingData.map {
                        CallSignalingData(
                            CallIds.of(CallIds.DEMO_SLOT, it.callId),
                            it.data(),
                        )
                    }
                } else {
                    accountSignalingData()
                }
            }

        private fun accountSignalingData(): Flow<CallSignalingData> =
            graphs.accounts.flatMapLatest { accounts ->
                if (accounts.isEmpty()) return@flatMapLatest emptyFlow()
                accounts
                    .map { account ->
                        account.repositories.callRepository().signalingData.map { data ->
                            CallSignalingData(CallIds.of(account.slot, data.callId), data.data())
                        }
                    }.merge()
            }

        override suspend fun startCall(
            userId: Long,
            isVideo: Boolean,
            protocol: CallProtocol,
        ): Outcome<Int> {
            val slot = if (demo.isDemo.value) CallIds.DEMO_SLOT else graphs.activeSlot.value
            val repository = repository(CallIds.of(slot, 0)) ?: return gone()
            return when (val started = repository.startCall(userId, isVideo, protocol)) {
                is Outcome.Success -> Outcome.Success(CallIds.of(slot, started.value))
                is Outcome.Failure -> started
            }
        }

        override suspend fun acceptCall(
            callId: Int,
            protocol: CallProtocol,
        ): Outcome<Unit> = repository(callId)?.acceptCall(CallIds.tdlibId(callId), protocol) ?: gone()

        override suspend fun discardCall(
            callId: Int,
            isDisconnected: Boolean,
            duration: Duration,
            isVideo: Boolean,
            connectionId: Long,
            inviteLink: String,
        ): Outcome<Unit> =
            repository(callId)
                ?.discardCall(CallIds.tdlibId(callId), isDisconnected, duration, isVideo, connectionId, inviteLink)
                ?: gone()

        override suspend fun rateCall(
            callId: Int,
            stars: Int,
            problems: Set<CallProblem>,
        ): Outcome<Unit> = repository(callId)?.rateCall(CallIds.tdlibId(callId), stars, problems) ?: gone()

        override suspend fun sendSignalingData(
            callId: Int,
            data: ByteArray,
        ): Outcome<Unit> = repository(callId)?.sendSignalingData(CallIds.tdlibId(callId), data) ?: gone()

        private fun repository(callId: Int): CallRepository? =
            when (val slot = CallIds.slotOf(callId)) {
                CallIds.DEMO_SLOT -> shown.get().takeIf { demo.isDemo.value }
                else -> graphs.repositories(slot)?.callRepository()
            }

        /** The call's account left the device: its call ended with it. */
        private fun <T> gone(): Outcome<T> = Outcome.Failure(DomainError.Unauthorized)
    }

/**
 * Each account's users, for the person of a call of any account ([ActiveCall.slot]); what the screens show now for
 * a call without an account (the demo's), and for one whose account left.
 */
internal fun interface CallUsers {
    fun of(slot: Int?): UserRepository
}

internal class AccountCallUsers
    @Inject
    constructor(
        private val graphs: AccountGraphs,
        // The shown graph's, asked at each use: it changes with a switch of accounts and with the demo.
        private val shown: Provider<UserRepository>,
    ) : CallUsers {
        override fun of(slot: Int?): UserRepository =
            slot?.let { graphs.repositories(it)?.userRepository() } ?: shown.get()
    }
