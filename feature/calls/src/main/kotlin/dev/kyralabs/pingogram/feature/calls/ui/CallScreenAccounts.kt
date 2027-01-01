package dev.kyralabs.pingogram.feature.calls.ui

import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.ConferenceCallRepository
import dev.kyralabs.pingogram.core.domain.repository.ContactRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupCallRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.feature.calls.ActiveCall
import dev.kyralabs.pingogram.feature.calls.ActiveGroupCall
import dev.kyralabs.pingogram.feature.calls.CallManager
import dev.kyralabs.pingogram.feature.calls.GroupCallManager
import dev.kyralabs.pingogram.feature.calls.service.RepositoryGroupCallChats
import dev.kyralabs.pingogram.feature.calls.slot
import javax.inject.Inject
import javax.inject.Provider

/** What a call's screens read of the call's account (`docs/adr/0031-multiple-accounts.md`). */
internal class CallScreenAccount(
    val groupCalls: GroupCallRepository,
    val conferences: ConferenceCallRepository,
    val chats: GroupCallChats,
    val users: UserRepository,
    val contacts: ContactRepository,
)

/** The account of the call the user is in, for its screens; a seam for their tests. */
internal interface CallScreenAccounts {
    /**
     * The account the voice chat or call going on belongs to, whichever account the screens show; with none going on,
     * or for the demo's, what the screens show now, which is where a call started here goes out from.
     */
    fun current(): CallScreenAccount

    /** What the screens show now: the account of a voice chat to join, whatever call goes on in another account. */
    fun shown(): CallScreenAccount
}

/** The slot of the account of the call going on; null without a call, and for the demo's. */
internal fun interface CurrentCallSlot {
    fun slot(): Int?
}

/** The voice chat's account, else the one-to-one call's. */
internal fun currentCallSlot(
    groupCall: ActiveGroupCall?,
    call: ActiveCall?,
): Int? = groupCall?.slot ?: call?.slot

internal class ManagersCallSlot
    @Inject
    constructor(
        private val groupCallManager: GroupCallManager,
        private val callManager: CallManager,
    ) : CurrentCallSlot {
        override fun slot(): Int? = currentCallSlot(groupCallManager.call.value, callManager.call.value)
    }

internal class RunningCallAccounts
    @Inject
    constructor(
        private val graphs: AccountGraphs,
        private val call: CurrentCallSlot,
        private val shown: Provider<ShownCallScreenAccount>,
    ) : CallScreenAccounts {
        /** The call's account; without a call, or once its account left the device, what the screens show now. */
        override fun current(): CallScreenAccount {
            val account = call.slot()?.let(graphs::repositories) ?: return shown()
            return CallScreenAccount(
                account.groupCallRepository(),
                account.conferenceCallRepository(),
                RepositoryGroupCallChats(account.chatRepository()),
                account.userRepository(),
                account.contactRepository(),
            )
        }

        override fun shown(): CallScreenAccount = shown.get().account
    }

/** The shown graph's parts as a [CallScreenAccount]: the demo's while the demo shows. Made anew at each use. */
internal class ShownCallScreenAccount
    @Inject
    constructor(
        groupCalls: GroupCallRepository,
        conferences: ConferenceCallRepository,
        chats: ChatRepository,
        users: UserRepository,
        contacts: ContactRepository,
    ) {
        val account = CallScreenAccount(groupCalls, conferences, RepositoryGroupCallChats(chats), users, contacts)
    }
