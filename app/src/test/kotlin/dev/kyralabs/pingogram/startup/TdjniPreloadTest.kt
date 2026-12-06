package dev.kyralabs.pingogram.startup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** TDLib's native library, loaded ahead of TDLib's start on a thread of its own. */
class TdjniPreloadTest {
    private val loaded = CopyOnWriteArrayList<String>()
    private val threads = CopyOnWriteArrayList<Thread>()
    private val uncaught = CopyOnWriteArrayList<Throwable>()

    private fun preload(load: (String) -> Unit = { loaded += it }) =
        TdjniPreload(
            loadLibrary = load,
            newThread = { runnable ->
                Thread(runnable, TdjniPreload.THREAD_NAME)
                    .apply { setUncaughtExceptionHandler { _, error -> uncaught += error } }
                    .also { threads += it }
            },
            traced = { _, block -> block() },
        )

    private fun awaitThreads() = threads.forEach { it.join(TIMEOUT_MILLIS) }

    @Test
    fun `loads TDLib's library on a thread of its own`() {
        preload().start()
        awaitThreads()

        assertEquals(listOf(TdjniPreload.LIBRARY), loaded)
        assertEquals(listOf(TdjniPreload.THREAD_NAME), threads.map { it.name })
    }

    @Test
    fun `a library that fails to load leaves the process running`() {
        listOf(UnsatisfiedLinkError("no tdjni"), SecurityException("denied")).forEach { error ->
            preload(load = { throw error }).start()
        }
        awaitThreads()

        assertEquals(2, threads.size)
        assertTrue(uncaught.isEmpty(), "$uncaught")
    }

    @Test
    fun `never loads the library twice, however often and from wherever it is started`() {
        val preload = preload()
        val ready = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(CALLERS)
        repeat(CALLERS) {
            pool.execute {
                ready.await()
                preload.start()
            }
        }

        ready.countDown()
        pool.shutdown()
        pool.awaitTermination(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        preload.start()
        awaitThreads()

        assertEquals(listOf(TdjniPreload.LIBRARY), loaded)
        assertEquals(1, threads.size)
    }

    private companion object {
        const val CALLERS = 8
        const val TIMEOUT_MILLIS = 5_000L
    }
}
