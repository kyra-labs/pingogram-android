package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The connection's state as the chat list's header shows it (`REQUIREMENTS.md` FR-L5): [ConnectionStatus.Ready] until
 * a state that is not lasted [after], so a connection made within it shows no pill and the screen stays still while
 * TDLib opens; then each state at once while the pill shows, and Ready at once, which hides it.
 */
internal fun Flow<ConnectionStatus>.pacedForPill(after: Duration = ConnectionPillDelay): Flow<ConnectionStatus> =
    channelFlow {
        var showing = false
        send(ConnectionStatus.Ready)
        distinctUntilChanged().collectLatest { status ->
            val notReady = status != ConnectionStatus.Ready
            if (notReady && !showing) delay(after)
            showing = notReady
            send(status)
        }
    }.distinctUntilChanged()

/** How long the connection may be away before the header says so: longer than TDLib takes to open at a start. */
internal val ConnectionPillDelay: Duration = 1.seconds
