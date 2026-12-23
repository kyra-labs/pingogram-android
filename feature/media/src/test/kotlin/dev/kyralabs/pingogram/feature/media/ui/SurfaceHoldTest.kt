package dev.kyralabs.pingogram.feature.media.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** What a page's surface is from one composition to the next ([SurfaceHold]), as its video leaves the player. */
class SurfaceHoldTest {
    private val hold = SurfaceHold()
    private val starting = playback(showsFrame = false)
    private val playing = playback(showsFrame = true)

    @Test
    fun `a playing video has a surface, covered until its first frame shows`() {
        val before = hold.next(starting, holds = true)
        val after = hold.next(playing, holds = true)

        assertEquals(true, before?.covered)
        assertEquals(false, after?.covered)
        assertEquals("the first frame must not change the surface", before?.key, after?.key)
        assertNull(hold.held)
    }

    @Test
    fun `a video that showed a frame keeps its surface, uncovered and with the same key, once it leaves the player`() {
        val surface = hold.next(playing, holds = true)

        val left = hold.next(null, holds = true)

        assertEquals(PageSurface(checkNotNull(surface).key, covered = false), left)
        assertNotNull(hold.held)
    }

    @Test
    fun `a held surface is gone once released`() {
        hold.next(playing, holds = true)
        hold.next(null, holds = true)

        hold.release(checkNotNull(hold.held))

        assertNull(hold.held)
        assertNull(hold.next(null, holds = true))
    }

    @Test
    fun `a video that never showed a frame is not held`() {
        hold.next(starting, holds = true)

        assertNull(hold.next(null, holds = true))
        assertNull(hold.held)
    }

    @Test
    fun `without holding, the surface goes with the playback`() {
        hold.next(playing, holds = false)

        assertNull(hold.next(null, holds = false))
        assertNull(hold.held)
    }

    @Test
    fun `a playback that returns while the surface is held gets a surface with a new key, covered`() {
        val first = hold.next(playing, holds = true)
        hold.next(null, holds = true)

        val returned = hold.next(starting, holds = true)

        assertNotEquals(first?.key, returned?.key)
        assertEquals(true, returned?.covered)
        assertNull(hold.held)
    }

    @Test
    fun `asking again with the same playback gives the same answer`() {
        // While playing, once it left the player, and as it returns to the held surface.
        for (playback in listOf(starting, playing, null, starting)) {
            val first = hold.next(playback, holds = true)
            val held = hold.held

            assertEquals("asked again for $playback", first, hold.next(playback, holds = true))
            assertEquals("held after asking again for $playback", held, hold.held)
        }
    }

    private fun playback(showsFrame: Boolean) =
        VideoPlayback(messageId = 1, isPlaying = true, showsFrame = showsFrame, progress = { 0f })
}
