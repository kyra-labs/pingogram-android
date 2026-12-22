package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.benchmark.traceprocessor.TraceProcessor
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The photo editor (`docs/adr/0054-photo-editor.md` §6) on a 50-megapixel photo, opened from Saved Messages' attach
 * preview:
 *
 * - **Opening it** (≤ 200 ms): the app's `openPhotoEditor` section, from the tap on "Edit" until the photo is drawn.
 * - **Drawing** 20 strokes (no frame over 32 ms, stutter ≤ 0.5%): the frames while UiAutomator draws, and no others.
 *
 * Nothing is sent. Each iteration shares the photo to Saved Messages ([openPhotoPreview]) and, once its trace ended,
 * takes it back out ([dropPhoto]). Run it with `tools/benchmark/photo_editor.py`, which puts the photo on the phone
 * and removes it afterwards; it needs a signed-in app on the device (`docs/PERFORMANCE.md` §9).
 */
@RunWith(AndroidJUnit4::class)
class PhotoEditorBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun openCompilationNone() = open(CompilationMode.None())

    @Test
    fun openBaselineProfile() = open(CompilationMode.Partial(BaselineProfileMode.Require))

    @Test
    fun drawCompilationNone() = draw(CompilationMode.None())

    @Test
    fun drawBaselineProfile() = draw(CompilationMode.Partial(BaselineProfileMode.Require))

    @OptIn(ExperimentalMetricApi::class)
    private fun open(compilationMode: CompilationMode) =
        measure(
            compilationMode = compilationMode,
            metric = TraceSectionMetric(OPEN_PHOTO_EDITOR),
            iterations = OPENINGS,
        ) {
            openPhotoEditor()
            // The section ends with the frame after the one "Done" was enabled in.
            device.waitForIdle()
        }

    private fun draw(compilationMode: CompilationMode) {
        measure(
            compilationMode = compilationMode,
            metric = FrameTimingMetric(),
            iterations = DRAWINGS,
            prepare = {
                openPhotoEditor()
                startDrawing()
            },
            // Were the strokes to miss the photo, the frames would measure nothing.
            verify = { drawingCanvas(STROKES) },
        ) {
            drawStrokes(drawingCanvas(strokes = 0))
        }
    }

    /**
     * Measures [block] with [metric], the photo in the attach preview and [prepare] done before it; after it, checks
     * [verify] and takes the photo out again, outside the trace.
     */
    @OptIn(ExperimentalMetricApi::class)
    private fun measure(
        compilationMode: CompilationMode,
        metric: Metric,
        iterations: Int,
        prepare: MacrobenchmarkScope.() -> Unit = {},
        verify: MacrobenchmarkScope.() -> Unit = {},
        block: MacrobenchmarkScope.() -> Unit,
    ) {
        var scope: MacrobenchmarkScope? = null
        val afterTrace =
            AfterTrace {
                scope?.run {
                    droppingPhotoOnFailure(verify)
                    dropPhoto()
                }
            }
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(metric, afterTrace),
            compilationMode = compilationMode,
            iterations = iterations,
            setupBlock = {
                scope = this
                pressHome()
                startActivityAndWait()
                returnToChatList()
                droppingPhotoOnFailure {
                    openPhotoPreview()
                    prepare()
                }
            },
        ) { droppingPhotoOnFailure(block) }
    }
}

/** Runs [block]; where it fails, the photo leaves the app before Macrobenchmark stops it, if that still works. */
private fun MacrobenchmarkScope.droppingPhotoOnFailure(block: MacrobenchmarkScope.() -> Unit) {
    var done = false
    try {
        block()
        done = true
    } finally {
        if (!done) runCatching { dropPhoto() }
    }
}

/**
 * Runs [action] between two iterations: measures nothing, but Macrobenchmark reads an iteration's metrics once its
 * trace has ended, with the app still running, and stops the app after the last. So what tidies up is in no trace, and
 * is done after the last iteration too, which no `setupBlock` follows.
 */
@OptIn(ExperimentalMetricApi::class)
private class AfterTrace(
    private val action: () -> Unit,
) : TraceMetric() {
    override fun getMeasurements(
        captureInfo: CaptureInfo,
        traceSession: TraceProcessor.Session,
    ): List<Measurement> {
        action()
        return emptyList()
    }
}

/** :core:ui's PhotoEditorTrace.SECTION. */
private const val OPEN_PHOTO_EDITOR = "openPhotoEditor"

private const val OPENINGS = 10
private const val DRAWINGS = 5
