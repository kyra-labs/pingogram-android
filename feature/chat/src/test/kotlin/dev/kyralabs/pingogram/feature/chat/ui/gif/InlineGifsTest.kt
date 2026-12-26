package dev.kyralabs.pingogram.feature.chat.ui.gif

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.compose.ui.unit.IntSize
import dev.kyralabs.pingogram.core.ui.transition.SurfacePlayback
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Which GIFs play in their bubbles (`docs/adr/0048-animated-content-plays-in-the-chat.md`): at most the cap at once,
 * only downloaded ones, none starting during a fling, and none while out of view, out of focus or turned off.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class InlineGifsTest {
    private val players = FakeGifPlayers()

    @Test
    fun `the cap is four at most, and two fewer than the device's hardware decoders`() {
        assertEquals(4, InlineGifCap.of(hardwareDecoders = 16))
        assertEquals(4, InlineGifCap.of(hardwareDecoders = 6))
        assertEquals(3, InlineGifCap.of(hardwareDecoders = 5))
        assertEquals(0, InlineGifCap.of(hardwareDecoders = 2))
        assertEquals(0, InlineGifCap.of(hardwareDecoders = 0))
    }

    @Test
    fun `plays at most the cap at once, and the next waiting GIF when one leaves`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slots = List(3) { gifs.shownSlot("gif$it") }
            runCurrent()

            assertEquals(listOf(true, true, false), slots.map { it.hasTurn })
            assertEquals(setOf("gif0", "gif1"), players.playing)

            slots[0].leave()
            runCurrent()

            assertTrue(slots[2].hasTurn)
            assertEquals(setOf("gif1", "gif2"), players.playing)
        }

    @Test
    fun `a GIF whose file is not on the device does not play`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot(path = null)
            runCurrent()

            assertFalse(slot.hasTurn)
            assertEquals(emptySet<String>(), players.playing)

            slot.path = "gif"
            runCurrent()
            assertEquals(setOf("gif"), players.playing)
        }

    @Test
    fun `none starts while the list scrolls, and those playing go on`() =
        runTest {
            val gifs = gifs(cap = 2)
            val playing = gifs.shownSlot("playing")
            runCurrent()

            gifs.setSettled(false)
            val arriving = gifs.shownSlot("arriving")
            runCurrent()

            assertTrue(playing.hasTurn)
            assertFalse(arriving.hasTurn)
            assertEquals(setOf("playing"), players.playing)

            gifs.setSettled(true)
            runCurrent()
            assertEquals(setOf("playing", "arriving"), players.playing)
        }

    @Test
    fun `stops while less than a fifth of the bubble is in view, and plays again when it is back`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()

            slot.visible = false
            runCurrent()
            assertFalse(slot.hasTurn)
            assertEquals(emptySet<String>(), players.playing)

            slot.visible = true
            runCurrent()
            assertEquals(setOf("gif"), players.playing)
            assertEquals(0.2f, InlineGifs.MIN_VISIBLE_FRACTION)
        }

    @Test
    fun `stops while the window has no focus`() =
        runTest {
            val gifs = gifs(cap = 2)
            gifs.shownSlot("gif")
            runCurrent()

            gifs.setFocused(false)
            runCurrent()
            assertEquals(emptySet<String>(), players.playing)

            gifs.setFocused(true)
            runCurrent()
            assertEquals(setOf("gif"), players.playing)
        }

    @Test
    fun `stops while the animations around it are paused, and plays again after`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()

            gifs.setPaused(true)
            runCurrent()
            assertFalse(slot.hasTurn)
            assertEquals(emptySet<String>(), players.playing)

            gifs.setPaused(false)
            runCurrent()
            assertEquals(setOf("gif"), players.playing)
        }

    @Test
    fun `held as its screen leaves, a GIF decodes no more and keeps its turn`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()

            gifs.setPlayback(SurfacePlayback.Hold)
            runCurrent()

            assertTrue(slot.hasTurn)
            assertEquals(emptySet<String>(), players.playing)
        }

    @Test
    fun `while held, out of view or paused, a GIF keeps its turn, and none takes one`() =
        runTest {
            val gifs = gifs(cap = 2)
            val held = gifs.shownSlot("held")
            runCurrent()
            gifs.setPlayback(SurfacePlayback.Hold)

            held.visible = false
            gifs.setPaused(true)
            gifs.setPaused(false)
            val arriving = gifs.shownSlot("arriving")
            held.surface = surface
            runCurrent()

            assertTrue(held.hasTurn)
            assertFalse(arriving.hasTurn)
            assertEquals(emptySet<String>(), players.playing)
            assertEquals(listOf("held"), players.started)
        }

    @Test
    fun `while held, the window losing its focus takes the turns at once`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()
            gifs.setPlayback(SurfacePlayback.Hold)

            gifs.setFocused(false)

            assertFalse(slot.hasTurn)
        }

    @Test
    fun `released, held GIFs give their turns up, and none takes one`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()
            gifs.setPlayback(SurfacePlayback.Hold)

            gifs.setPlayback(SurfacePlayback.Release)
            val arriving = gifs.shownSlot("arriving")
            runCurrent()

            assertFalse(slot.hasTurn)
            assertFalse(arriving.hasTurn)
            assertEquals(emptySet<String>(), players.playing)
        }

    @Test
    fun `playing again after a hold, a GIF with its turn starts again`() =
        runTest {
            val gifs = gifs(cap = 2)
            gifs.shownSlot("gif")
            runCurrent()
            gifs.setPlayback(SurfacePlayback.Hold)
            runCurrent()

            gifs.setPlayback(SurfacePlayback.Play)
            runCurrent()

            assertEquals(setOf("gif"), players.playing)
            assertEquals(listOf("gif", "gif"), players.started)
        }

    @Test
    fun `shows stills while GIFs are turned off, by reduced motion or power saving`() =
        runTest {
            val gifs = gifs(cap = 2)
            gifs.setEnabled(false)
            val slot = gifs.shownSlot("gif")
            runCurrent()

            assertFalse(slot.hasTurn)
            assertEquals(emptySet<String>(), players.playing)
        }

    @Test
    fun `a GIF that cannot play keeps its still and gives its turn to the next`() =
        runTest {
            players.unplayable += "broken"
            val gifs = gifs(cap = 1)
            val broken = gifs.shownSlot("broken")
            val next = gifs.shownSlot("next")
            runCurrent()

            assertFalse(broken.hasTurn)
            assertTrue(next.hasTurn)
            assertEquals(setOf("next"), players.playing)
            assertEquals(listOf("broken", "next"), players.started)
        }

    @Test
    fun `a slot has no display size until its player reports one, then holds it`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            val other = gifs.shownSlot("other")
            runCurrent()
            assertNull(slot.displaySize)

            players.report("gif", IntSize(1280, 720))

            assertEquals(IntSize(1280, 720), slot.displaySize)
            assertNull(other.displaySize)
        }

    @Test
    fun `another file in the same slot does not keep the first one's display size`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()
            players.report("gif", IntSize(1280, 720))

            slot.path = "other"
            runCurrent()

            assertNull(slot.displaySize)
        }

    @Test
    fun `a slot keeps its display size while it has no turn, and takes the next report after`() =
        runTest {
            val gifs = gifs(cap = 2)
            val slot = gifs.shownSlot("gif")
            runCurrent()
            players.report("gif", IntSize(1280, 720))

            slot.visible = false
            runCurrent()
            assertFalse(slot.hasTurn)
            assertEquals(IntSize(1280, 720), slot.displaySize)

            slot.visible = true
            runCurrent()
            assertTrue(slot.hasTurn)
            assertEquals(IntSize(1280, 720), slot.displaySize)

            players.report("gif", IntSize(720, 1280))
            assertEquals(IntSize(720, 1280), slot.displaySize)
        }

    private fun TestScope.gifs(cap: Int) = InlineGifs(cap, players, backgroundScope)

    /** A bubble on screen showing the GIF at [path], with its surface up whenever it has a turn. */
    private fun InlineGifs.shownSlot(path: String?): GifSlot =
        slot().also { slot ->
            slot.path = path
            slot.visible = true
            slot.surface = surface
        }

    private val surface = Surface(SurfaceTexture(0))
}

/** Plays nothing: records which paths play, until cancelled; [unplayable] ones end at once. */
private class FakeGifPlayers : GifPlayers {
    val playing = mutableSetOf<String>()
    val started = mutableListOf<String>()
    val unplayable = mutableSetOf<String>()
    private val listeners = mutableMapOf<String, (IntSize) -> Unit>()

    /** The file at [path], playing, says it is shown at [size]. */
    fun report(
        path: String,
        size: IntSize,
    ) = checkNotNull(listeners[path]) { "Never played" }(size)

    override suspend fun play(
        path: String,
        surface: Surface,
        onDisplaySize: (IntSize) -> Unit,
    ) {
        started += path
        listeners[path] = onDisplaySize
        if (path in unplayable) return
        playing += path
        try {
            awaitCancellation()
        } finally {
            playing -= path
        }
    }

    override fun close() = Unit
}
