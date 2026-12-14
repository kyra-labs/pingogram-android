package dev.kyralabs.pingogram.feature.calls.engine

import io.github.pytgcalls.media.AudioDescription
import io.github.pytgcalls.media.MediaSource
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class NtgCallsPlaybackTest {
    private val speaker = AudioDescription(MediaSource.EXTERNAL, SAMPLE_RATE, CHANNELS, "", true)

    @Test
    fun `a call plays the other side's audio from the microphone slot`() {
        val description = callPlayback(speaker, watching = false)

        assertSame(speaker, description.microphone)
        assertNull(description.speaker)
        assertNull(description.camera)
        assertNull(description.screen)
    }

    @Test
    fun `a call requests camera and screen video only while watched`() {
        val description = callPlayback(speaker, watching = true)

        assertSame(speaker, description.microphone)
        assertNull(description.speaker)
        assertNotNull(description.camera)
        assertNotNull(description.screen)
    }

    @Test
    fun `a voice chat plays its audio from the microphone slot`() {
        val description = groupCallPlayback(speaker, watching = true)

        assertSame(speaker, description.microphone)
        assertNull(description.speaker)
        assertNotNull(description.camera)
        assertNull(description.screen)
    }

    @Test
    fun `a voice chat omits video when nobody is watching`() {
        val description = groupCallPlayback(speaker, watching = false)

        assertSame(speaker, description.microphone)
        assertNull(description.speaker)
        assertNull(description.camera)
        assertNull(description.screen)
    }
}

private const val SAMPLE_RATE = 48_000
private const val CHANNELS = 1
