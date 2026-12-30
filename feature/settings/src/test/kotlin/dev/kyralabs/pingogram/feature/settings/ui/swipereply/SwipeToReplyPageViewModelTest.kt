package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeSwipeToReplySettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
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

@OptIn(ExperimentalCoroutinesApi::class)
class SwipeToReplyPageViewModelTest {
    private val settings = FakeSwipeToReplySettingsRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `nothing is chosen until the setting is read, then a choice is saved and shows`() =
        runTest {
            val viewModel = SwipeToReplyPageViewModel(settings)
            assertNull(viewModel.uiState.value.direction)
            runCurrent()
            assertEquals(SwipeToReplyDirection.TowardEnd, viewModel.uiState.value.direction)

            viewModel.onEvent(SwipeToReplyPageEvent.SetDirection(SwipeToReplyDirection.TowardStart))
            runCurrent()

            assertEquals(SwipeToReplyDirection.TowardStart, settings.direction.value)
            assertEquals(SwipeToReplyDirection.TowardStart, viewModel.uiState.value.direction)
        }

    @Test
    fun `a choice that cannot be saved stays as it was, with a snackbar`() =
        runTest {
            val full = DomainError.Unknown(0, "Disk full")
            val failing =
                object : SwipeToReplySettingsRepository by settings {
                    override suspend fun setDirection(direction: SwipeToReplyDirection) = Outcome.Failure(full)
                }
            val viewModel = SwipeToReplyPageViewModel(failing)
            val effects = mutableListOf<SwipeToReplyPageEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }

            viewModel.onEvent(SwipeToReplyPageEvent.SetDirection(SwipeToReplyDirection.TowardStart))
            runCurrent()

            assertEquals(SwipeToReplyDirection.TowardEnd, viewModel.uiState.value.direction)
            assertEquals(listOf<SwipeToReplyPageEffect>(SwipeToReplyPageEffect.ShowError(full)), effects)
        }
}
