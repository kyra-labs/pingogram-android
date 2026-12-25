package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.SendingState
import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.outgoing
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** [ChatSendWait]: when a slow mode makes the user wait, what it holds back and what it says then. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatSendWaitTest {
    private val time = TestTimeSource()
    private val slowMode = MutableStateFlow<SlowMode?>(null)
    private val history = MutableStateFlow(history())
    private val effects = mutableListOf<ChatEffect>()
    private val states = mutableListOf<SendWait?>()
    private val gate = ChatSendWait(slowMode, history) { effects += it }

    private val idle = SlowMode(delaySeconds = DELAY, sendAllowedAt = null)

    private fun TestScope.collect() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { gate.state.collect { states += it } }
        runCurrent()
    }

    private fun TestScope.shows(
        mode: SlowMode?,
        messages: ChatHistory = history(),
    ) {
        slowMode.value = mode
        history.value = messages
        runCurrent()
    }

    private fun refuses(event: ChatEvent = ChatEvent.Send()) = gate.refuses(event, isEditing = false) { false }

    private fun counting() = SlowMode(DELAY, time.markNow() + 20.seconds)

    private fun sending(id: Long = 1): Message = outgoing(id, sendingState = SendingState.Pending)

    @Test
    fun `without slow mode nothing waits and nothing is refused, also while an own message is being sent`() =
        runTest {
            collect()
            assertNull(states.last())
            assertFalse(refuses())

            shows(null, history(sending()))

            assertNull(states.last())
            assertFalse(refuses())
            assertEquals(emptyList<ChatEffect>(), effects)
        }

    @Test
    fun `while Telegram counts, the state is the wait and a send is refused and explained with the delay`() =
        runTest {
            collect()
            val mode = counting()

            shows(mode)

            assertEquals(SendWait(mode.sendAllowedAt, DELAY), states.last())
            assertTrue(refuses())
            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(DELAY, 20)), effects)
        }

    @Test
    fun `while an own message is being sent, the wait has no time and a second send is refused`() =
        runTest {
            collect()

            shows(idle, history(sending()))

            assertEquals(SendWait(null, DELAY), states.last())
            assertTrue(refuses())
            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(DELAY)), effects)
        }

    @Test
    fun `a message that failed releases the wait`() =
        runTest {
            collect()
            shows(idle, history(sending()))

            val failed = SendingState.Failed(DomainError.Network, canRetry = true, retryAt = null)
            shows(idle, history(outgoing(1, sendingState = failed)))

            assertNull(states.last())
            assertFalse(refuses())
            assertEquals(emptyList<ChatEffect>(), effects)
        }

    @Test
    fun `sent messages and someone else's messages hold nobody`() =
        runTest {
            collect()

            shows(idle, history(outgoing(1), message(2), message(3, sendingState = SendingState.Pending)))

            assertNull(states.last())
            assertFalse(refuses())
        }

    @Test
    fun `once the slow mode's flow says the wait is over, the state is null and a send passes`() =
        runTest {
            collect()
            shows(counting())

            shows(idle)

            assertNull(states.last())
            assertFalse(refuses())
            assertEquals(emptyList<ChatEffect>(), effects)
        }

    @Test
    fun `a wait whose time has passed refuses nothing, even before the flow said so`() =
        runTest {
            collect()
            val mode = counting()
            shows(mode)

            time += 20.seconds

            assertEquals(SendWait(mode.sendAllowedAt, DELAY), states.last())
            assertFalse(refuses())
            assertEquals(emptyList<ChatEffect>(), effects)
        }

    @Test
    fun `a tap on the waiting button explains while waiting`() =
        runTest {
            collect()
            shows(counting())

            assertTrue(refuses(VoiceEvent.ExplainWait))

            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(DELAY, 20)), effects)
        }

    @Test
    fun `a tap on the waiting button is swallowed without an effect when nothing waits`() =
        runTest {
            collect()
            shows(idle)

            assertTrue(refuses(VoiceEvent.ExplainWait))

            assertEquals(emptyList<ChatEffect>(), effects)
        }

    @Test
    fun `a tap says how long is left of a long wait`() =
        runTest {
            collect()
            shows(quarterOfAnHour(left = 12.minutes + 30.seconds))

            assertTrue(refuses(VoiceEvent.ExplainWait))

            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(QUARTER, 750)), effects)
        }

    @Test
    fun `a started second counts as a whole one`() =
        runTest {
            collect()
            shows(quarterOfAnHour(left = 750.seconds))

            time += 400.milliseconds
            refuses(VoiceEvent.ExplainWait)
            time += 749.seconds + 200.milliseconds
            refuses(VoiceEvent.ExplainWait)

            assertEquals(
                listOf<ChatEffect>(ChatEffect.SlowModeWait(QUARTER, 750), ChatEffect.SlowModeWait(QUARTER, 1)),
                effects,
            )
        }

    @Test
    fun `the time left is never more than the mode's delay`() =
        runTest {
            collect()
            shows(quarterOfAnHour(left = 15.minutes + 1.seconds))

            refuses(VoiceEvent.ExplainWait)

            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(QUARTER, QUARTER.toLong())), effects)
        }

    @Test
    fun `while the own message is being sent, the explanation has no time left`() =
        runTest {
            collect()
            shows(SlowMode(QUARTER, sendAllowedAt = null), history(sending()))

            refuses(VoiceEvent.ExplainWait)

            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(QUARTER, leftSeconds = null)), effects)
        }

    @Test
    fun `a refused send says how long is left, as a tap does`() =
        runTest {
            collect()
            shows(quarterOfAnHour(left = 12.minutes + 30.seconds))

            assertTrue(refuses(ChatEvent.Send()))

            assertEquals(listOf<ChatEffect>(ChatEffect.SlowModeWait(QUARTER, 750)), effects)
        }

    private fun quarterOfAnHour(left: Duration) = SlowMode(QUARTER, time.markNow() + left)

    @Test
    fun `nothing is refused while nobody collects the state`() =
        runTest {
            shows(counting(), history(sending()))

            assertFalse(refuses())
            assertEquals(emptyList<ChatEffect>(), effects)
        }

    @Test
    fun `the state does not change with time passing alone`() =
        runTest {
            collect()
            shows(counting())
            val before = states.toList()

            repeat(30) {
                time += 1.seconds
                advanceTimeBy(1.seconds)
                runCurrent()
            }

            assertEquals(before, states)
        }

    private companion object {
        const val DELAY = 30
        const val QUARTER = 900
    }
}
