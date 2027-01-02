package dev.kyralabs.pingogram.feature.calls.ui

import androidx.compose.runtime.compositionLocalOf
import dev.kyralabs.pingogram.core.domain.repository.AccountGraphs
import dev.kyralabs.pingogram.core.domain.repository.DemoRepository
import dev.kyralabs.pingogram.feature.calls.ActiveCall
import dev.kyralabs.pingogram.feature.calls.ActiveGroupCall
import dev.kyralabs.pingogram.feature.calls.CallManager
import dev.kyralabs.pingogram.feature.calls.GroupCallManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

/**
 * The slot of the account a call's screens ask for their people's pictures (`Avatar`'s `account`), while it is not
 * the account the screens show; null otherwise, so that the pictures share the shown account's memory cache
 * (`docs/adr/0031-multiple-accounts.md`).
 */
internal val LocalCallPictureAccount = compositionLocalOf<Int?> { null }

/** [LocalCallPictureAccount] for the call going on, as the call and the shown account change. */
internal class CallPictures
    @Inject
    constructor(
        graphs: AccountGraphs,
        demo: DemoRepository,
        groupCalls: GroupCallManager,
        calls: CallManager,
    ) {
        val account: Flow<Int?> = callPictureAccount(groupCalls.call, calls.call, graphs.activeSlot, demo.isDemo)
    }

/**
 * The call's account ([currentCallSlot]) while another one shows, or the demo does, which is no account's; null for a
 * call of the shown account, for the demo's and without a call.
 */
internal fun callPictureAccount(
    groupCall: Flow<ActiveGroupCall?>,
    call: Flow<ActiveCall?>,
    activeSlot: Flow<Int>,
    isDemo: Flow<Boolean>,
): Flow<Int?> =
    combine(groupCall, call, activeSlot, isDemo) { group, one, active, demo ->
        currentCallSlot(group, one)?.takeIf { demo || it != active }
    }.distinctUntilChanged()
