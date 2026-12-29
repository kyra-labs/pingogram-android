package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeListenSettingsRepository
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
    private val listen = FakeListenSettingsRepository()

    private fun viewModel(settings: MessageMenuSettingsRepository = this.settings) =
        MessageMenuPageViewModel(settings, listen)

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
            val viewModel = viewModel()
            assertNull(viewModel.uiState.value.style)
            runCurrent()
            assertEquals(MessageMenuStyle.NextToMessage, viewModel.uiState.value.style)

            viewModel.onEvent(MessageMenuPageEvent.SetStyle(MessageMenuStyle.FromBottom))
            runCurrent()

            assertEquals(MessageMenuStyle.FromBottom, settings.style.value)
            assertEquals(MessageMenuStyle.FromBottom, viewModel.uiState.value.style)
        }

    @Test
    fun `an action switched off is saved and shows, and so is one switched on again`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()
            assertEquals(emptySet<MessageMenuItem>(), viewModel.uiState.value.switchedOff)

            viewModel.onEvent(MessageMenuPageEvent.SetShown(MessageMenuItem.Copy, shown = false))
            viewModel.onEvent(MessageMenuPageEvent.SetShown(MessageMenuItem.Report, shown = false))
            runCurrent()
            assertEquals(setOf(MessageMenuItem.Copy, MessageMenuItem.Report), settings.switchedOff.value)
            assertEquals(settings.switchedOff.value, viewModel.uiState.value.switchedOff)

            viewModel.onEvent(MessageMenuPageEvent.SetShown(MessageMenuItem.Copy, shown = true))
            runCurrent()
            assertEquals(setOf(MessageMenuItem.Report), viewModel.uiState.value.switchedOff)
        }

    @Test
    fun `Listen is there only while messages can be listened to`() =
        runTest {
            val viewModel = viewModel()
            runCurrent()
            assertEquals(true, viewModel.uiState.value.listens)

            listen.setEnabled(false)
            runCurrent()

            assertEquals(false, viewModel.uiState.value.listens)
        }

    @Test
    fun `a choice that cannot be saved stays as it was, with a snackbar`() =
        runTest {
            val full = DomainError.Unknown(0, "Disk full")
            val failing =
                object : MessageMenuSettingsRepository by settings {
                    override suspend fun setStyle(style: MessageMenuStyle) = Outcome.Failure(full)

                    override suspend fun setShown(
                        item: MessageMenuItem,
                        shown: Boolean,
                    ) = Outcome.Failure(full)
                }
            val viewModel = viewModel(failing)
            val effects = mutableListOf<MessageMenuPageEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }

            viewModel.onEvent(MessageMenuPageEvent.SetStyle(MessageMenuStyle.FromBottom))
            runCurrent()

            assertEquals(MessageMenuStyle.NextToMessage, viewModel.uiState.value.style)
            assertEquals(listOf<MessageMenuPageEffect>(MessageMenuPageEffect.ShowError(full)), effects)

            viewModel.onEvent(MessageMenuPageEvent.SetShown(MessageMenuItem.Copy, shown = false))
            runCurrent()

            assertEquals(emptySet<MessageMenuItem>(), viewModel.uiState.value.switchedOff)
            assertEquals(List(2) { MessageMenuPageEffect.ShowError(full) }, effects)
        }
}
