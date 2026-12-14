package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus.Connecting
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus.Ready
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus.Updating
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus.WaitingForNetwork
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.milliseconds

/** The header's connection state ([pacedForPill]): a state that is not Ready shows once it lasted a second. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionPillPaceTest {
    private val status = MutableStateFlow(Connecting)

    @Test
    fun `a start that connects within the second shows no pill`() =
        runTest {
            val shown = shown()

            advanceTimeBy(ConnectionPillDelay - 1.milliseconds)
            status.value = Updating
            advanceTimeBy(ConnectionPillDelay - 1.milliseconds)
            status.value = Ready
            advanceTimeBy(ConnectionPillDelay * 2)

            assertEquals(listOf(Ready), shown)
        }

    @Test
    fun `a state away from Ready shows once it lasted a second, and Ready hides it at once`() =
        runTest {
            val shown = shown()

            advanceTimeBy(ConnectionPillDelay - 1.milliseconds)
            assertEquals(listOf(Ready), shown)
            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(listOf(Ready, Connecting), shown)

            status.value = Ready
            runCurrent()
            assertEquals(listOf(Ready, Connecting, Ready), shown)
        }

    @Test
    fun `while the pill shows, the next state shows at once`() =
        runTest {
            status.value = WaitingForNetwork
            val shown = shown()
            advanceTimeBy(ConnectionPillDelay)
            runCurrent()

            status.value = Connecting
            runCurrent()
            status.value = Updating
            runCurrent()

            assertEquals(listOf(Ready, WaitingForNetwork, Connecting, Updating), shown)
        }

    @Test
    fun `once hidden, the next time away waits a second again`() =
        runTest {
            status.value = Ready
            val shown = shown()

            status.value = Connecting
            advanceTimeBy(ConnectionPillDelay)
            runCurrent()
            status.value = Ready
            runCurrent()
            status.value = Updating
            advanceTimeBy(ConnectionPillDelay - 1.milliseconds)

            assertEquals(listOf(Ready, Connecting, Ready), shown)
            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(listOf(Ready, Connecting, Ready, Updating), shown)
        }

    /** What the header shows, collected from now on. */
    private fun TestScope.shown(): List<ConnectionStatus> {
        val shown = mutableListOf<ConnectionStatus>()
        backgroundScope.launch(
            UnconfinedTestDispatcher(testScheduler),
        ) { status.pacedForPill().collect { shown += it } }
        return shown
    }
}
