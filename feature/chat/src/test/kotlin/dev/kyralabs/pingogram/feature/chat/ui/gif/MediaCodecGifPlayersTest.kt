package dev.kyralabs.pingogram.feature.chat.ui.gif

import android.graphics.SurfaceTexture
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaExtractor
import org.robolectric.shadows.util.DataSource

/** [MediaCodecGifPlayers] says what size a file's video track is shown at, as its format gives it. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MediaCodecGifPlayersTest {
    @Test
    fun `reports the coded size of a plain track`() =
        runTest {
            assertEquals(listOf(IntSize(720, 576)), reported("plain", format()))
        }

    @Test
    fun `reports a turned track with its sides swapped`() =
        runTest {
            val format = format().apply { setInteger(MediaFormat.KEY_ROTATION, 90) }

            assertEquals(listOf(IntSize(576, 720)), reported("turned", format))
        }

    @Test
    fun `reports a track with wide pixels widened`() =
        runTest {
            assertEquals(listOf(IntSize(960, 576)), reported("wide", widePixels()))
        }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    fun `before Android 11 the pixels count as square`() =
        runTest {
            assertEquals(listOf(IntSize(720, 576)), reported("old", widePixels()))
        }

    private fun format(): MediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 720, 576)

    private fun widePixels(): MediaFormat =
        format().apply {
            setInteger(MediaFormat.KEY_PIXEL_ASPECT_RATIO_WIDTH, 4)
            setInteger(MediaFormat.KEY_PIXEL_ASPECT_RATIO_HEIGHT, 3)
        }

    /** What playing a file of one [format] track reports; stopped at once after, before any decoding. */
    private fun TestScope.reported(
        name: String,
        format: MediaFormat,
    ): List<IntSize> {
        val path = "/files/animations/$name.mp4"
        ShadowMediaExtractor.addTrack(DataSource.toDataSource(path), format, ByteArray(0))
        val players = MediaCodecGifPlayers("c2.test.avc.decoder", StandardTestDispatcher(testScheduler))
        val sizes = mutableListOf<IntSize>()
        var playing: Job? = null
        playing =
            launch {
                players.play(path, Surface(SurfaceTexture(0))) {
                    sizes += it
                    playing?.cancel()
                }
            }
        runCurrent()
        return sizes
    }
}
