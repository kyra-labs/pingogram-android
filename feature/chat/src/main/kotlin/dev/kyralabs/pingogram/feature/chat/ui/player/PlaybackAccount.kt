package dev.kyralabs.pingogram.feature.chat.ui.player

import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.DeviceAccount
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedMediaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/**
 * What the app's playback (`ChatPlayback`) needs of the account it plays for, which is the active one as each message
 * starts (the app outlives an account): its [files] and [media], and [ends], which emits once that account logs out or
 * another one becomes active, when nothing of it may play on, as what plays outlives its screen (NA-01).
 */
internal class PlaybackAccount(
    val files: () -> FileRepository,
    val media: () -> SharedMediaRepository,
    val ends: () -> Flow<Unit>,
)

/**
 * Emits when the account whose sign-in [steps] are logs out ([AuthStep.LoggingOut], or TDLib closes), or when another
 * of the device's [accounts] becomes active.
 */
internal fun accountEnds(
    steps: Flow<AuthStep>,
    accounts: Flow<List<DeviceAccount>>,
): Flow<Unit> =
    merge(
        steps.filter { it == AuthStep.LoggingOut || it == AuthStep.Closed }.map {},
        accounts
            .map { all -> all.firstOrNull { it.isActive }?.slot }
            .distinctUntilChanged()
            .drop(1)
            .map {},
    )
