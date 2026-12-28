package dev.kyralabs.pingogram.feature.settings.ui

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.PowerSaving
import dev.kyralabs.pingogram.core.domain.model.PowerSavingPart
import dev.kyralabs.pingogram.core.domain.repository.PrivacyScreenRepository
import dev.kyralabs.pingogram.core.testing.FakePowerSavingPolicy
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** [PrivacyScreenViewModel]: the switch in both states, a change that cannot be saved, and still samples. */
@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyScreenViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private class Settings : PrivacyScreenRepository {
        override val enabled = MutableStateFlow(false)
        var failure: DomainError? = null

        override suspend fun setEnabled(enabled: Boolean): Outcome<Unit> {
            failure?.let { return Outcome.Failure(it) }
            this.enabled.value = enabled
            return Outcome.Success(Unit)
        }
    }

    private val settings = Settings()
    private val powerSaving = FakePowerSavingPolicy()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `nothing until read, then off until turned on, which is saved, and off again`() =
        runTest(dispatcher) {
            val viewModel = PrivacyScreenViewModel(settings, powerSaving)
            assertNull(viewModel.enabled.value)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.enabled.collect {} }
            runCurrent()
            assertEquals(false, viewModel.enabled.value)

            viewModel.onCheckedChange(true)
            runCurrent()

            assertEquals(true, viewModel.enabled.value)
            assertEquals(true, settings.enabled.value)

            viewModel.onCheckedChange(false)
            runCurrent()

            assertEquals(false, viewModel.enabled.value)
            assertEquals(false, settings.enabled.value)
        }

    @Test
    fun `the samples hold still only while power saving stills stickers`() =
        runTest(dispatcher) {
            val viewModel = PrivacyScreenViewModel(settings, powerSaving)
            assertEquals(false, viewModel.still.value)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.still.collect {} }
            runCurrent()
            assertEquals(false, viewModel.still.value)

            powerSaving.inEffect.value = PowerSaving(persistentSetOf(PowerSavingPart.AnimatedStickers))
            runCurrent()

            assertEquals(true, viewModel.still.value)

            powerSaving.inEffect.value = PowerSaving(persistentSetOf(PowerSavingPart.Autoplay))
            runCurrent()

            assertEquals(false, viewModel.still.value)
        }

    @Test
    fun `a change that cannot be saved is an error, and the setting stays`() =
        runTest(dispatcher) {
            settings.failure = DomainError.Unknown(0, "Disk full")
            val viewModel = PrivacyScreenViewModel(settings, powerSaving)

            viewModel.errors.test {
                viewModel.onCheckedChange(true)
                runCurrent()

                assertEquals(DomainError.Unknown(0, "Disk full"), awaitItem())
            }
            assertEquals(false, settings.enabled.value)
        }
}
