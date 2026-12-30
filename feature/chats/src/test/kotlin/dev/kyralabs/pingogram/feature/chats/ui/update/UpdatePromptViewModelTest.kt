package dev.kyralabs.pingogram.feature.chats.ui.update

import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.sampleAppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** When the chat list tells of a newer version, and that its showing is what lets the daily check run. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdatePromptViewModelTest {
    private val updates = FakeAppUpdateRepository(AppUpdateStatus(update = sampleAppUpdate, showsCard = true))

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): UpdatePromptViewModel {
        val viewModel = UpdatePromptViewModel(updates)
        backgroundScope.launch { viewModel.versionName.collect {} }
        runCurrent()
        return viewModel
    }

    @Test
    fun `tells of the version until 'Not now'`() =
        runTest {
            val viewModel = viewModel()
            assertEquals("2.10.0", viewModel.versionName.value)

            viewModel.onEvent(UpdatePromptEvent.NotNow)
            runCurrent()

            assertNull(viewModel.versionName.value)
        }

    @Test
    fun `says nothing where Pingogram doesn't update itself, or without an update`() =
        runTest {
            val viewModel = viewModel()
            updates.isActive.value = false
            runCurrent()
            assertNull(viewModel.versionName.value)

            updates.isActive.value = true
            updates.status.update { it.copy(update = null) }
            runCurrent()
            assertNull(viewModel.versionName.value)
        }

    @Test
    fun `every time the list shows, a check may be due`() =
        runTest {
            val viewModel = viewModel()
            assertEquals(0, updates.dailyChecks)

            viewModel.onEvent(UpdatePromptEvent.ListShown)
            viewModel.onEvent(UpdatePromptEvent.ListShown)
            runCurrent()

            assertEquals(2, updates.dailyChecks)
        }
}
