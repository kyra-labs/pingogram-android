package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.kyralabs.pingogram.core.ui.haptics.AppHapticEffect
import dev.kyralabs.pingogram.core.ui.haptics.AppHaptics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The big heart's heartbeat: when each beat comes, and that it gives way to another heart's. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeartbeatTest {
    private val felt = mutableListOf<Pair<Long, AppHapticEffect>>()

    private fun TestScope.haptics() =
        object : AppHaptics {
            override val isOn = true

            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit

            override fun perform(effect: AppHapticEffect) {
                felt += currentTime to effect
            }
        }

    @Test
    fun `it beats six times, once`() =
        runTest {
            haptics().beat(isNewest = { true })

            assertEquals(
                listOf(0L, 170L, 800L, 970L, 1_600L, 1_770L).mapIndexed { beat, millis ->
                    millis to AppHapticEffect.Heartbeat(beat)
                },
                felt,
            )
        }

    @Test
    fun `it stops as another heart's begins`() =
        runTest {
            haptics().beat(isNewest = { currentTime < 800 })

            assertEquals(listOf(0L, 170L), felt.map { it.first })
        }
}
