package dev.kyralabs.pingogram.feature.chat.ui.gif

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.math.abs

/** The trace counter of the GIFs playing follows each start and stop, in order, from any thread. */
class PlayingGifsTest {
    private val names = mutableListOf<String>()
    private val values = mutableListOf<Long>()
    private val playing =
        PlayingGifs { name, value ->
            names += name
            values += value
        }

    @Test
    fun `each start and stop sets the counter to the GIFs playing`() {
        playing.started()
        playing.started()
        playing.stopped()
        playing.started()
        playing.stopped()
        playing.stopped()

        assertEquals(listOf(1L, 2L, 1L, 2L, 1L, 0L), values)
        assertTrue(names.all { it == GifTrace.PLAYING })
    }

    @Test
    fun `starts and stops on many threads set the values in the order they changed`() {
        val go = CountDownLatch(1)
        val decoders =
            (0 until THREADS).map {
                thread {
                    go.await()
                    repeat(GIFS) {
                        playing.started()
                        playing.stopped()
                    }
                }
            }
        go.countDown()
        decoders.forEach(Thread::join)

        assertEquals(THREADS * GIFS * 2, values.size)
        assertEquals(0L, values.last())
        assertTrue((listOf(0L) + values).zipWithNext().all { (before, after) -> abs(after - before) == 1L })
        assertTrue(values.all { it in 0L..THREADS.toLong() })
    }

    private companion object {
        const val THREADS = 4
        const val GIFS = 500
    }
}
