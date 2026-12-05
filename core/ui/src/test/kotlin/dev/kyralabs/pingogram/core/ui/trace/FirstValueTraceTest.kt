package dev.kyralabs.pingogram.core.ui.trace

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** [untilFirstValue]: one section per collection, from its start to its first value, always closed. */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstValueTraceTest {
    private val events = mutableListOf<String>()

    private fun <T> Flow<T>.recorded() =
        untilFirstValue(begin = { events += "begin $it" }, end = { events += "end $it" })

    @Test
    fun `the section ends at the first value, and later values pass through without one`() =
        runTest {
            val values = flowOf(1, 2, 3).onEach { events += "value $it" }.recorded().toList()

            assertEquals(listOf(1, 2, 3), values)
            val cookie = events.first().removePrefix("begin ")
            assertEquals(listOf("begin $cookie", "value 1", "end $cookie", "value 2", "value 3"), events)
        }

    @Test
    fun `while no value has come, the section stays open`() =
        runTest(UnconfinedTestDispatcher()) {
            val upstream = MutableSharedFlow<Int>()
            val job = launch { upstream.recorded().collect { } }

            assertEquals(1, events.size)
            upstream.emit(1)
            assertEquals(2, events.size)
            job.cancel()
        }

    @Test
    fun `a collection cancelled or ended before any value still closes its section`() =
        runTest(UnconfinedTestDispatcher()) {
            val started = CompletableDeferred<Unit>()
            val job =
                launch {
                    flow<Int> {
                        started.complete(Unit)
                        CompletableDeferred<Unit>().await()
                    }.recorded().collect { }
                }
            started.await()
            job.cancel()
            emptyFlow<Int>().recorded().toList()

            assertEquals(4, events.size)
            assertEquals(events[0].removePrefix("begin "), events[1].removePrefix("end "))
            assertEquals(events[2].removePrefix("begin "), events[3].removePrefix("end "))
        }

    @Test
    fun `each collection has a section of its own`() =
        runTest {
            val flow = flowOf(1).recorded()
            flow.first()
            flow.first()

            val cookies = events.map { it.substringAfter(' ') }
            assertEquals(cookies[0], cookies[1])
            assertEquals(cookies[2], cookies[3])
            assertEquals(true, cookies[0] != cookies[2])
        }
}
