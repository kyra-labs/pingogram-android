package dev.kyralabs.pingogram.di

import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.testing.FakeAccountGraphs
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** [ShownAccount]: the demo while it is on, which the accounts' graphs never have; otherwise the active account. */
class ShownAccountTest {
    private val first = DownloadedFiles(emptyMap())
    private val second = DownloadedFiles(emptyMap())
    private val demo = DownloadedFiles(emptyMap())
    private val firstSteps = MutableSharedFlow<AuthStep>()
    private val graphs =
        FakeAccountGraphs(persistentListOf(account(0, first, firstSteps), account(1, second)), activeSlot = 1)
    private val isDemo = MutableStateFlow(false)
    private val shown = ShownAccount(graphs, isDemo) { demo }

    @Test
    fun `shows the active account, and the demo while it is on, which the accounts' graphs never learn of`() {
        val before = shown.slot to shown.files()
        isDemo.value = true
        val inDemo = shown.slot to shown.files()
        isDemo.value = false
        val after = shown.slot to shown.files()

        assertEquals(1 to second, before)
        assertEquals(ShownAccount.DEMO_SLOT to demo, inDemo)
        assertEquals(1 to second, after)
        assertEquals(1, graphs.activeSlot.value)
        assertNull(graphs.repositories(ShownAccount.DEMO_SLOT))
    }

    @Test
    fun `an account's files stay its own in the demo, and the demo's are no one's once it is off`() {
        isDemo.value = true
        val firstInDemo = shown.files(slot = 0)
        isDemo.value = false

        assertSame(first, firstInDemo)
        assertNull(shown.files(ShownAccount.DEMO_SLOT))
        assertNull(shown.files(slot = 2))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `its files are stale as the demo turns on and off, as for the accounts' own reasons, and not before`() =
        runTest {
            var stale = 0
            backgroundScope.launch { shown.staleFiles().collect { stale++ } }
            runCurrent()
            val atFirst = stale
            isDemo.value = true
            runCurrent()
            val demoOn = stale
            isDemo.value = false
            runCurrent()
            val demoOff = stale
            graphs.active.value = 0
            runCurrent()
            val switched = stale
            firstSteps.emit(AuthStep.Closed)
            runCurrent()

            assertEquals(listOf(0, 1, 2, 3, 4), listOf(atFirst, demoOn, demoOff, switched, stale))
        }
}
