package dev.kyralabs.pingogram.benchmark

import android.os.SystemClock
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Frame timing while two video stickers play at once in a chat, the most that
 * `docs/adr/0048-animated-content-plays-in-the-chat.md` lets play. Their decoding and conversion run off the main
 * thread and the RenderThread, so the frames should stay as smooth as in a still chat. No budget yet: the owner records
 * its baseline on a phone.
 *
 * It opens Saved Messages, the one chat the benchmarks open, lets the stickers start, then measures [PLAY_MILLIS] of
 * them playing. Needs a signed-in app on the device (`docs/PERFORMANCE.md` §9) whose two latest messages in Saved
 * Messages are video stickers, so both show when the chat opens: send them once before running it. Android 10 or
 * later: below that, video stickers are stills.
 */
@RunWith(AndroidJUnit4::class)
class VideoStickerBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun videoStickersCompilationNone() = videoStickers(CompilationMode.None())

    @Test
    fun videoStickersBaselineProfile() = videoStickers(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun videoStickers(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                returnToChatList()
                openSavedMessages()
                // Opening the chat is not measured: its stickers start playing once their files are on the device.
                SystemClock.sleep(START_MILLIS)
            },
        ) {
            SystemClock.sleep(PLAY_MILLIS)
        }
    }
}

private const val START_MILLIS = 2_000L
private const val PLAY_MILLIS = 5_000L

private const val ITERATIONS = 5
