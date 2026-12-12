package dev.kyralabs.pingogram.startup

import dev.kyralabs.pingogram.core.domain.model.AppearanceSettings
import dev.kyralabs.pingogram.core.domain.repository.LockState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstFrameInputsTest {
    private val appearance = MutableStateFlow<AppearanceSettings?>(null)
    private val screenPrivacy = MutableStateFlow<Any?>(null)
    private val lock = MutableStateFlow(LockState.Unknown)
    private val languageApplied = MutableStateFlow(false)
    private val inputs = FirstFrameInputs(appearance, screenPrivacy, lock, languageApplied)

    private fun knowAll() {
        appearance.value = AppearanceSettings()
        screenPrivacy.value = Unit
        lock.value = LockState.Unlocked
        languageApplied.value = true
    }

    @Test
    fun `an activity started in a process that read them knows them at once, without waiting`() =
        runTest {
            knowAll()

            val wait = launch(start = CoroutineStart.UNDISPATCHED) { inputs.awaitKnown() }

            assertTrue(inputs.known)
            // Nothing ran since: the activity's onCreate ends main.awaitSettings itself.
            assertTrue(wait.isCompleted)
        }

    @Test
    fun `waits until the last of them is read`() =
        runTest {
            val wait = launch { inputs.awaitKnown() }
            appearance.value = AppearanceSettings()
            screenPrivacy.value = Unit
            lock.value = LockState.Locked
            runCurrent()

            assertFalse(inputs.known)
            assertFalse(wait.isCompleted)

            languageApplied.value = true
            runCurrent()

            assertTrue(inputs.known)
            assertTrue(wait.isCompleted)
        }

    @Test
    fun `a lock state still unknown keeps it waiting`() =
        runTest {
            knowAll()
            lock.value = LockState.Unknown

            assertFalse(inputs.known)
        }

    @Test
    fun `runs the action at once where all are known, else once the last is read`() =
        runTest {
            var ran = 0
            knowAll()
            inputs.whenKnown(this) { ran++ }
            assertEquals(1, ran)

            languageApplied.value = false
            inputs.whenKnown(this) { ran++ }
            runCurrent()
            assertEquals(1, ran)

            languageApplied.value = true
            runCurrent()
            assertEquals(2, ran)
        }
}
