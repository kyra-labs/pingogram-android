package dev.kyralabs.pingogram.feature.chats.ui.snow

import dev.kyralabs.pingogram.core.domain.model.PowerSaving
import dev.kyralabs.pingogram.core.domain.model.PowerSavingPart
import dev.kyralabs.pingogram.core.testing.FakeChatListSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakePowerSavingPolicy
import dev.kyralabs.pingogram.feature.chats.ui.FakeWallClock
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** When the holidays' snow may fall (`REQUIREMENTS.md` FR-X31): its season, once per opening of the app, its switch. */
@OptIn(ExperimentalCoroutinesApi::class)
class HolidaySnowViewModelTest {
    private val settings = FakeChatListSettingsRepository()
    private val powerSaving = FakePowerSavingPolicy()
    private val app = AppInFront()
    private val openings = HolidaySnowOpenings(app.lifecycle)
    private var clock = FakeWallClock(at("2026-12-24T09:00:00Z"))

    @BeforeEach
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @ParameterizedTest
    @CsvSource(
        "2026-12-23T23:59:00Z, false",
        "2026-12-24T00:00:00Z, true",
        "2027-01-01T23:59:00Z, true",
        "2027-01-02T00:00:00Z, false",
    )
    fun `it may fall from 24 December to 1 January, and on no day around them`(
        time: String,
        isSeason: Boolean,
    ) = runTest {
        clock = FakeWallClock(at(time))

        assertEquals(if (isSeason) MAY_FALL else NOTHING, viewModel().uiState.value)
    }

    @Test
    fun `the day is the phone's, not UTC's`() =
        runTest {
            // 24 December has begun in India, where the phone is, and not in UTC.
            clock = FakeWallClock(at("2026-12-23T18:30:00Z"), ZoneId.of("Asia/Kolkata"))

            assertEquals(MAY_FALL, viewModel().uiState.value)
        }

    @ParameterizedTest
    @ValueSource(longs = [1, 60])
    fun `it falls once in each opening of the app, back after a second as after a minute`(seconds: Long) =
        runTest {
            val viewModel = HolidaySnowViewModel(settings, powerSaving, openings, clock)
            repeat(3) {
                val screen = show(viewModel)
                assertEquals(MAY_FALL, viewModel.uiState.value)

                viewModel.onEvent(HolidaySnowEvent.Started)

                assertEquals(FELL, viewModel.uiState.value)
                screen.cancel()
                app.leave()
                testScheduler.advanceTimeBy(seconds.seconds)
                app.open()
            }
        }

    @Test
    fun `in the same opening it does not fall again, for a new view model either`() =
        runTest {
            viewModel().onEvent(HolidaySnowEvent.Started)

            // As after a rotation, or on the way back from another tab.
            assertEquals(FELL, viewModel().uiState.value)
        }

    @Test
    fun `midnight starts none, and takes none away`() =
        runTest {
            val viewModel = viewModel()
            clock.setTime(at("2026-12-25T00:00:00Z"))
            assertEquals(MAY_FALL, viewModel.uiState.value)

            viewModel.onEvent(HolidaySnowEvent.Started)
            clock.setTime(at("2026-12-26T00:00:00Z"))
            assertEquals(FELL, viewModel.uiState.value)
        }

    @Test
    fun `the season beginning with the chats on screen starts none until the next opening, and its end ends it`() =
        runTest {
            clock = FakeWallClock(at("2026-12-23T23:59:00Z"))
            val viewModel = viewModel()
            assertEquals(NOTHING, viewModel.uiState.value)

            clock.setTime(at("2026-12-24T00:00:00Z"))
            assertEquals(FELL, viewModel.uiState.value)
            app.leave()
            app.open()
            assertEquals(MAY_FALL, viewModel.uiState.value)

            clock.setTime(at("2027-01-02T00:00:00Z"))
            assertEquals(NOTHING, viewModel.uiState.value)
        }

    @Test
    fun `outside the season nothing counts the app's openings`() =
        runTest {
            clock = FakeWallClock(at("2026-12-23T09:00:00Z"))
            viewModel()
            assertEquals(0, app.lifecycle.observerCount)

            clock.setTime(at("2026-12-24T09:00:00Z"))
            assertEquals(1, app.lifecycle.observerCount)
        }

    @Test
    fun `back after a while, it waits to hear whether it still may fall`() =
        runTest {
            val viewModel = HolidaySnowViewModel(settings, powerSaving, openings, clock)
            show(viewModel).cancel()
            app.leave()
            testScheduler.advanceTimeBy(1.minutes)
            powerSaving.inEffect.value = PowerSaving(persistentSetOf(PowerSavingPart.entries.first()))
            app.open()

            val seen = mutableListOf<HolidaySnowUiState>()
            show(viewModel, seen)

            assertEquals(setOf(NOTHING), seen.toSet())
        }

    @Test
    fun `turning the decorations off ends it, and turning them on again starts it only if this opening had none`() =
        runTest {
            settings.setShowHolidayDecorations(false)
            val viewModel = viewModel()
            assertEquals(NOTHING, viewModel.uiState.value)

            settings.setShowHolidayDecorations(true)
            assertEquals(MAY_FALL, viewModel.uiState.value)

            viewModel.onEvent(HolidaySnowEvent.Started)
            settings.setShowHolidayDecorations(false)
            assertEquals(HolidaySnowUiState(isAllowed = false, untilNextOpening = true), viewModel.uiState.value)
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

    /** A view model whose state the Chats header reads. */
    private fun TestScope.viewModel() = HolidaySnowViewModel(settings, powerSaving, openings, clock).also { show(it) }

    /** Reads the state of [viewModel] into [seen], as the Chats header does while the app is in front. */
    private fun TestScope.show(
        viewModel: HolidaySnowViewModel,
        seen: MutableList<HolidaySnowUiState> = mutableListOf(),
    ): Job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect(seen::add) }

    private companion object {
        val NOTHING = HolidaySnowUiState()
        val MAY_FALL = HolidaySnowUiState(isAllowed = true)
        val FELL = HolidaySnowUiState(isAllowed = true, untilNextOpening = true)

        fun at(time: String): Instant = Instant.parse(time)
    }
}
