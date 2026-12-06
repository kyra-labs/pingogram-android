package dev.kyralabs.pingogram.feature.chat.ui.gif

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** [GifDecoderLookup]: the platform's codec list is asked once, whatever asks after it. */
class GifDecoderLookupTest {
    private var finds = 0

    @Test
    fun `the decoder is looked up once, however many conversations ask for it`() =
        runTest {
            val lookup = GifDecoderLookup { DECODER.also { finds++ } }

            val found = List(3) { lookup.decoder(StandardTestDispatcher(testScheduler)) }

            assertEquals(List(3) { DECODER }, found)
            assertEquals(1, finds)
        }

    @Test
    fun `a device without one is looked up once too`() =
        runTest {
            val lookup = GifDecoderLookup { null.also { finds++ } }

            val first = lookup.decoder(StandardTestDispatcher(testScheduler))
            val second = lookup.decoder(StandardTestDispatcher(testScheduler))

            assertNull(first)
            assertNull(second)
            assertEquals(1, finds)
        }

    private companion object {
        val DECODER = HardwareDecoder(name = "c2.test.avc.decoder", instances = 6)
    }
}
