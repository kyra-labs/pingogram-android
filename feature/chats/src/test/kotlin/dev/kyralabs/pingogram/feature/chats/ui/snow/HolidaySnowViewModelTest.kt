package dev.kyralabs.pingogram.feature.chats.ui.snow

import dev.kyralabs.pingogram.core.domain.model.PowerSaving
import dev.kyralabs.pingogram.core.domain.model.PowerSavingPart
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeHolidaySnowRepository
import dev.kyralabs.pingogram.core.testing.FakePowerSavingPolicy
import dev.kyralabs.pingogram.feature.chats.ui.FakeWallClock
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** When the holidays' snow may fall in the Chats header (`REQUIREMENTS.md` FR-X31): its season, once a day, its switch. */
@OptIn(ExperimentalCoroutinesApi::class)
class HolidaySnowViewModelTest {
    private val settings = FakeChatListSettingsRepository()
    private val powerSaving = FakePowerSavingPolicy()
    private val snow = FakeHolidaySnowRepository()
    private var clock = FakeWallClock(at("2026-12-24T09:00:00Z"))

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `it may fall from 24 December to 1 January, and on no day around them`() =
        runTest {
            clock = FakeWallClock(at("2026-12-23T23:59:00Z"))
            val viewModel = viewModel()
            assertEquals(NOTHING, viewModel.uiState.value)

            clock.setTime(at("2026-12-24T00:00:00Z"))
            assertEquals(MAY_FALL, viewModel.uiState.value)
            clock.setTime(at("2027-01-01T23:59:00Z"))
            assertEquals(MAY_FALL, viewModel.uiState.value)

            clock.setTime(at("2027-01-02T00:00:00Z"))
            assertEquals(NOTHING, viewModel.uiState.value)
        }

    @Test
    fun `the day is the phone's, not UTC's`() =
        runTest {
            // 24 December has begun in India, where the phone is, and not in UTC.
            clock = FakeWallClock(at("2026-12-23T18:30:00Z"), ZoneId.of("Asia/Kolkata"))
            val viewModel = viewModel()
            assertEquals(MAY_FALL, viewModel.uiState.value)

            viewModel.onEvent(HolidaySnowEvent.Started)

            assertEquals(LocalDate.of(2026, 12, 24), snow.lastFell.value)
        }

    @Test
    fun `once it starts it has fallen today, for a new view model too, and it may fall again the next day`() =
        runTest {
            val viewModel = viewModel()

            viewModel.onEvent(HolidaySnowEvent.Started)

            assertEquals(FELL, viewModel.uiState.value)
            assertEquals(FELL, viewModel().uiState.value)
            clock.setTime(at("2026-12-24T23:59:00Z"))
            assertEquals(FELL, viewModel.uiState.value)
            clock.setTime(at("2026-12-25T00:00:00Z"))
            assertEquals(MAY_FALL, viewModel.uiState.value)
        }

    @Test
    fun `a day that cannot be saved still counts while the app runs`() =
        runTest {
            snow.saves = false
            val viewModel = viewModel()

            viewModel.onEvent(HolidaySnowEvent.Started)

            assertEquals(FELL, viewModel.uiState.value)
        }

    @Test
    fun `turning the decorations off ends it, and turning them on again plays it only if it has not fallen today`() =
        runTest {
            settings.setShowHolidayDecorations(false)
            val viewModel = viewModel()
            assertEquals(NOTHING, viewModel.uiState.value)

            settings.setShowHolidayDecorations(true)
            assertEquals(MAY_FALL, viewModel.uiState.value)

            viewModel.onEvent(HolidaySnowEvent.Started)
            settings.setShowHolidayDecorations(false)
            assertEquals(HolidaySnowUiState(isAllowed = false, fellToday = true), viewModel.uiState.value)
            settings.setShowHolidayDecorations(true)
            assertEquals(FELL, viewModel.uiState.value)
        }

    @ParameterizedTest
    @EnumSource(PowerSavingPart::class)
    fun `power saving that turns anything off keeps it from falling`(part: PowerSavingPart) =
        runTest {
            val viewModel = viewModel()

            powerSaving.inEffect.value = PowerSaving(persistentSetOf(part))
            assertEquals(NOTHING, viewModel.uiState.value)

            powerSaving.inEffect.value = PowerSaving.None
            assertEquals(MAY_FALL, viewModel.uiState.value)
        }

    private fun TestScope.viewModel(): HolidaySnowViewModel {
        val viewModel = HolidaySnowViewModel(settings, powerSaving, snow, clock)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    private companion object {
        val NOTHING = HolidaySnowUiState()
        val MAY_FALL = HolidaySnowUiState(isAllowed = true)
        val FELL = HolidaySnowUiState(isAllowed = true, fellToday = true)

        fun at(time: String): Instant = Instant.parse(time)
    }
}
