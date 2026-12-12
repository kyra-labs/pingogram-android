package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.domain.model.Transfers
import dev.kyralabs.pingogram.core.domain.repository.TransferRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * What the Chats tab's Downloads button shows (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Entry (1)): nothing, the
 * downloads the user started while they run, or that they are done, for a few seconds after the last one ended.
 */
@Immutable
sealed interface HeaderDownloads {
    /** No download the user started runs, nor just ended: no button. */
    data object Hidden : HeaderDownloads

    /**
     * [files] download, at [progress] from 0 to 1 (null while TDLib knows none of the sizes): the transfers
     * notification's figure, which counts the files being sent beside them.
     */
    data class Running(
        val files: Int,
        val progress: Float?,
    ) : HeaderDownloads

    /** The last download ended a moment ago: the check, until the button leaves. */
    data object Done : HeaderDownloads
}

/**
 * The Downloads button's state from the transfers the user started: [HeaderDownloads.Running] while any download
 * runs, then [HeaderDownloads.Done] for [hold] once the last one ended, then [HeaderDownloads.Hidden]. A download
 * starting during the hold shows at once. Files being sent alone show nothing; they are in their chats.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Transfers>.headerDownloads(hold: Duration = DONE_HOLD): Flow<HeaderDownloads> =
    flow {
        // Per collection: one that starts after downloads ended shows no check for them.
        var ran = false
        val running =
            map { transfers ->
                transfers.takeIf { it.downloads > 0 }?.let { HeaderDownloads.Running(it.downloads, it.progress) }
            }.distinctUntilChanged()
        emitAll(
            running.transformLatest { now ->
                if (now != null) {
                    ran = true
                    emit(now)
                } else {
                    if (ran) {
                        emit(HeaderDownloads.Done)
                        delay(hold)
                    }
                    ran = false
                    emit(HeaderDownloads.Hidden)
                }
            },
        )
    }.distinctUntilChanged()

/** How long the check shows once the last download ended (owner decision 2026-12-11, confirmed 2026-12-11). */
internal val DONE_HOLD = 3.seconds

/** The Chats tab's Downloads button's state ([headerDownloads]) for its header to read. */
@HiltViewModel
class HeaderDownloadsViewModel
    @Inject
    constructor(
        transfers: TransferRepository,
    ) : ViewModel() {
        val downloads: StateFlow<HeaderDownloads> =
            transfers.transfers
                .headerDownloads()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HeaderDownloads.Hidden)

        private companion object {
            /** Keeps the state through a rotation, as every screen's view model does. */
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }
