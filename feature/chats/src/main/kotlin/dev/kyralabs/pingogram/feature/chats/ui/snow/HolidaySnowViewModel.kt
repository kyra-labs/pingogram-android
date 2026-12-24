package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.holiday.isHolidaySeason
import dev.kyralabs.pingogram.core.domain.repository.ChatListSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.HolidaySnowRepository
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

/**
 * Whether the holidays' snow may fall in the Chats header now (`REQUIREMENTS.md` FR-X31). It starts only while it is
 * [isAllowed] and has not [fellToday]; falling, it ends early once it is no longer allowed. What the screen alone
 * knows (reduced motion, selection mode, a scrolled header) is the header's to ask.
 */
@Immutable
data class HolidaySnowUiState(
    /** It is the holidays, their decorations are on, and power saving turns nothing off. */
    val isAllowed: Boolean = false,
    /** It started falling today, whether it fell to its end or not. */
    val fellToday: Boolean = false,
)

/** What the Chats header reports of the snow. */
sealed interface HolidaySnowEvent {
    /** The snow starts falling: from now on it has fallen today. */
    data object Started : HolidaySnowEvent
}

/**
 * The rules of the holidays' snow ([HolidaySnowUiState]): from 24 December to 1 January ([isHolidaySeason], by the
 * phone's date), once a day, unless Appearance → "Holiday decorations" is off or power saving is on. The rest of the
 * year it reads nothing but the date.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HolidaySnowViewModel
    @Inject
    constructor(
        private val settingsRepository: ChatListSettingsRepository,
        private val powerSaving: PowerSavingPolicy,
        private val snowRepository: HolidaySnowRepository,
        private val clock: WallClock,
    ) : ViewModel() {
        /** The day it last started here, which counts at once and also if it cannot be saved. */
        private val started = MutableStateFlow<LocalDate?>(null)

        val uiState: StateFlow<HolidaySnowUiState> =
            clock.minutes
                .map(::dateOf)
                .distinctUntilChanged()
                .flatMapLatest { today ->
                    if (isHolidaySeason(today)) snowOn(today) else flowOf(HolidaySnowUiState())
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HolidaySnowUiState())

        fun onEvent(event: HolidaySnowEvent) {
            when (event) {
                HolidaySnowEvent.Started -> {
                    val today = dateOf(clock.now())
                    started.value = today
                    viewModelScope.launch { snowRepository.setLastFell(today) }
                }
            }
        }

        private fun snowOn(today: LocalDate): Flow<HolidaySnowUiState> =
            combine(
                settingsRepository.settings,
                powerSaving.inEffect,
                snowRepository.lastFell,
                started,
            ) { settings, saving, lastFell, started ->
                HolidaySnowUiState(
                    isAllowed = settings.showHolidayDecorations && saving.off.isEmpty(),
                    fellToday = lastFell == today || started == today,
                )
            }

        private fun dateOf(time: Instant): LocalDate = time.atZone(clock.zone()).toLocalDate()

        private companion object {
            /** Keeps the state through a rotation, as every screen's view model does. */
            const val STOP_TIMEOUT_MILLIS = 5_000L
        }
    }
