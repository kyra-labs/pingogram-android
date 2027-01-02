package dev.kyralabs.pingogram.feature.calls

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.ConferenceCallRepository
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupCallRepository
import dev.kyralabs.pingogram.feature.calls.service.RepositoryChatTitles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Provider

/**
 * The account a voice chat or conference call was joined from (`docs/adr/0031-multiple-accounts.md`), which it asks
 * until it ends, whichever account the screens show then: its group calls, its conference calls, its chats' titles.
 */
internal class GroupCallAccount(
    /** The account's slot; null for the demo (`docs/adr/0034-demo-mode-for-store-review.md`). */
    val slot: Int?,
    val groupCalls: GroupCallRepository,
    val conferences: ConferenceCallRepository,
    val titles: ChatTitles,
    /** Whether the account is on the device and signed in (the demo: still shown), then every change. */
    val present: Flow<Boolean> = flowOf(true),
) {
    /** Whether [other] is this account: the same slot, held by the same account. */
    fun isSame(other: GroupCallAccount): Boolean = slot == other.slot && groupCalls === other.groupCalls
}

/** Each account's [GroupCallAccount]; a seam for the manager's tests. */
internal fun interface GroupCallAccounts {
    /**
     * The account in [slot]; without one, the account the screens show now, or the demo while it shows. Null when the
     * account is not on the device.
     */
    fun of(slot: Int?): GroupCallAccount?
}

internal class AccountGroupCalls
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val graphs: AccountGraphs,
        private val demo: DemoRepository,
        // The shown graph's, which is the demo's while the demo shows; providers, as it changes with the demo.
        private val shownGroupCalls: Provider<GroupCallRepository>,
        private val shownConferences: Provider<ConferenceCallRepository>,
        private val shownChats: Provider<ChatRepository>,
    ) : GroupCallAccounts {
        override fun of(slot: Int?): GroupCallAccount? =
            when {
                slot != null -> account(slot)
                demo.isDemo.value -> demoAccount()
                else -> account(graphs.activeSlot.value)
            }

        private fun demoAccount() =
            GroupCallAccount(
                slot = null,
                groupCalls = shownGroupCalls.get(),
                conferences = shownConferences.get(),
                titles = RepositoryChatTitles(context, shownChats.get()),
                present = demo.isDemo,
            )

        private fun account(slot: Int): GroupCallAccount? {
            val repositories = graphs.repositories(slot) ?: return null
            val onDevice =
                graphs.accounts.map { all ->
                    all.any { it.slot == slot && it.repositories === repositories }
                }
            val signedIn = repositories.authRepository().authStep.map { it == AuthStep.Ready }
            return GroupCallAccount(
                slot = slot,
                groupCalls = repositories.groupCallRepository(),
                conferences = repositories.conferenceCallRepository(),
                titles = RepositoryChatTitles(context, repositories.chatRepository()),
                present = combine(onDevice, signedIn) { here, ready -> here && ready }.distinctUntilChanged(),
            )
        }
    }
