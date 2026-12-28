package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeMessageMenuSettingsRepository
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
class MessageMenuPageViewModelTest {
    private val settings = FakeMessageMenuSettingsRepository()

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
            val viewModel = MessageMenuPageViewModel(settings)
            assertNull(viewModel.uiState.value.style)
            runCurrent()
            assertEquals(MessageMenuStyle.NextToMessage, viewModel.uiState.value.style)

            viewModel.onEvent(MessageMenuPageEvent.SetStyle(MessageMenuStyle.FromBottom))
            runCurrent()

            assertEquals(MessageMenuStyle.FromBottom, settings.style.value)
            assertEquals(MessageMenuStyle.FromBottom, viewModel.uiState.value.style)
        }

    @Test
    fun `a choice that cannot be saved stays as it was, with a snackbar`() =
        runTest {
            val full = DomainError.Unknown(0, "Disk full")
            val failing =
                object : MessageMenuSettingsRepository by settings {
                    override suspend fun setStyle(style: MessageMenuStyle) = Outcome.Failure(full)
                }
            val viewModel = MessageMenuPageViewModel(failing)
            val effects = mutableListOf<MessageMenuPageEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }

            viewModel.onEvent(MessageMenuPageEvent.SetStyle(MessageMenuStyle.FromBottom))
            runCurrent()

            assertEquals(MessageMenuStyle.NextToMessage, viewModel.uiState.value.style)
            assertEquals(listOf<MessageMenuPageEffect>(MessageMenuPageEffect.ShowError(full)), effects)
        }
}
