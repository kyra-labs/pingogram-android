package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.holiday.isHolidaySeason
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.withIndex
import java.time.Instant
import javax.inject.Inject

/**
 * Whether the holidays' snow may fall in the Chats header now (`REQUIREMENTS.md` FR-X31). It starts only while it is
 * [isAllowed] and not [untilNextOpening]; falling, it ends early once it is no longer allowed. What the screen alone
 * knows (reduced motion, selection mode, a scrolled header) is the header's to ask.
 */
@Immutable
data class HolidaySnowUiState(
    /** It is the holidays, their decorations are on, and power saving turns nothing off. */
    val isAllowed: Boolean = false,
    /** It started falling in this opening of the app, whether it fell to its end or not: it waits for the next one. */
    val untilNextOpening: Boolean = false,
)

/** What the Chats header reports of the snow. */
sealed interface HolidaySnowEvent {
    /** The snow starts falling: from now on it has fallen in this opening of the app. */
    data object Started : HolidaySnowEvent
}

/**
 * The rules of the holidays' snow ([HolidaySnowUiState]): from 24 December to 1 January ([isHolidaySeason], by the
 * phone's date), once each time the app is opened ([HolidaySnowOpenings]), unless Appearance → "Holiday decorations" is
 * off or power saving is on. Midnight starts none, not even the season's first: with the chats on screen then, the snow
 * waits for the next opening. The rest of the year it reads nothing but the date.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HolidaySnowViewModel
    @Inject
    constructor(
        private val settingsRepository: ChatListSettingsRepository,
        private val powerSaving: PowerSavingPolicy,
        private val openings: HolidaySnowOpenings,
        private val clock: WallClock,
    ) : ViewModel() {
        val uiState: StateFlow<HolidaySnowUiState> =
            clock.minutes
                .map(::isSeason)
                .distinctUntilChanged()
                .withIndex()
                .flatMapLatest { (changes, isSeason) ->
                    // The season began with the chats on screen.
                    if (isSeason && changes > 0) openings.spend()
                    if (isSeason) snow() else flowOf(HolidaySnowUiState())
                }.stateIn(viewModelScope, WhileShown, HolidaySnowUiState())

        fun onEvent(event: HolidaySnowEvent) {
            when (event) {
                HolidaySnowEvent.Started -> openings.spend()
            }
        }

        private fun snow(): Flow<HolidaySnowUiState> =
            combine(
                settingsRepository.settings,
                powerSaving.inEffect,
                openings.isSpent,
            ) { settings, saving, isSpent ->
                HolidaySnowUiState(
                    isAllowed = settings.showHolidayDecorations && saving.off.isEmpty(),
                    untilNextOpening = isSpent,
                )
            }

        private fun isSeason(time: Instant): Boolean = isHolidaySeason(time.atZone(clock.zone()).toLocalDate())

        private companion object {
            /**
             * Keeps the state through a rotation, as every screen's view model does, and forgets it once the app has
             * been away longer: what held then may not hold as it comes back, and the snow would start for a moment.
             */
            val WhileShown = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000, replayExpirationMillis = 0)
        }
    }
