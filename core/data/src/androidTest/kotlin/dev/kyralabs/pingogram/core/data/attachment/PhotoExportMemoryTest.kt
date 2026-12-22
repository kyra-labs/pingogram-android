package dev.kyralabs.pingogram.core.data.attachment

import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyralabs.pingogram.core.domain.photoedit.PhotoEdit
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.max

/**
 * The memory the export of an edited 50-megapixel photo takes without compression (`docs/adr/0054-photo-editor.md`
 * §6): how far this process's PSS rises above its rest while [PhotoEditWriter] writes the photo, turned, at the size
 * an edited original goes out in. In Pingogram that export runs as the photo is sent, so it is measured here instead,
 * by calling the writer in this module's own test app: nothing is sent, and Pingogram is not even started. Its memory
 * is bitmaps, which are native, so it does not depend on how the code is compiled.
 *
 * Run it with `tools/benchmark/photo_editor.py`, which puts the photo on the phone and removes it afterwards. The
 * results are written as Macrobenchmark writes its own, for `tools/benchmark/compare.py` to check against the budget.
 */
@RunWith(AndroidJUnit4::class)
class PhotoExportMemoryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val directory = File(instrumentation.targetContext.cacheDir, "photo-export").apply { mkdirs() }

    @After
    fun deleteFiles() {
        directory.deleteRecursively()
    }

    @Test
    fun exportWithoutCompression() {
        val source = photo()
        val info = checkNotNull(AndroidMediaProcessor().imageInfo(source)) { "Android cannot read the photo." }
        assertEquals("The photo's size", PHOTO_WIDTH to PHOTO_HEIGHT, info.width to info.height)

        val rises = List(ITERATIONS) { risePssKb { export(source, info) } }

        report(rises)
    }

    /** The photo the script pushed, read through the shell, which owns it, into this app's cache. */
    private fun photo(): File {
        val file = File(directory, "photo.jpg")
        val pushed = instrumentation.uiAutomation.executeShellCommand("cat $PHONE_PHOTO")
        ParcelFileDescriptor.AutoCloseInputStream(pushed).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        check(file.length() > 0) {
            "No photo on the phone. Run this test with tools/benchmark/photo_editor.py (docs/PERFORMANCE.md §9)."
        }
        return file
    }

    private fun export(
        source: File,
        info: ImageInfo,
    ) {
        val target = File(directory, "edited.jpg")
        val edit = PhotoEdit(quarterTurns = 1)
        val written =
            runBlocking {
                PhotoEditWriter().write(source, info, edit, EDITED_ORIGINAL_MAX_SIDE, target, ORIGINAL_JPEG_QUALITY)
            }
        assertEquals(EditedPhoto.Written(EDITED_WIDTH, EDITED_HEIGHT), written)
    }

    /** How many kB this process's PSS rises above its rest while [block] runs, read with [SAMPLE_MILLIS] between. */
    private fun risePssKb(block: () -> Unit): Long {
        // The writer recycles its bitmaps, so the last export leaves nothing for a collection to free.
        Thread.sleep(REST_MILLIS)
        val rest = Debug.getPss()
        var peak = rest
        val running = AtomicBoolean(true)
        val sampler =
            thread {
                while (running.get()) {
                    peak = max(peak, Debug.getPss())
                    Thread.sleep(SAMPLE_MILLIS)
                }
            }
        try {
            block()
        } finally {
            running.set(false)
            sampler.join()
        }
        return peak - rest
    }

    private fun report(rises: List<Long>) {
        val sorted = rises.sorted()
        val metric =
            JSONObject()
                .put("minimum", sorted.first())
                .put("maximum", sorted.last())
                .put("median", sorted[sorted.size / 2])
                .put("runs", JSONArray(rises))
        val benchmark =
            JSONObject()
                .put("name", "exportWithoutCompression")
                .put("className", PhotoExportMemoryTest::class.java.name)
                .put("metrics", JSONObject().put("photoExportRisePssKb", metric))
        val build = JSONObject().put("brand", Build.BRAND).put("model", Build.MODEL)
        val results =
            JSONObject()
                .put("context", JSONObject().put("build", build))
                .put("benchmarks", JSONArray().put(benchmark))
        val output =
            checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")) {
                "Gradle gave no folder for the results."
            }
        File(output, "PhotoExportMemoryTest-benchmarkData.json").writeText(results.toString(2))
    }

    private companion object {
        /** Where `tools/benchmark/photo_editor.py` puts the photo (its `PHONE_PHOTO`), and the photo's size. */
        const val PHONE_PHOTO = "/data/local/tmp/pingogram-benchmark-photo.jpg"
        const val PHOTO_WIDTH = 8160
        const val PHOTO_HEIGHT = 6120

        /** The photo turned a quarter, its longer side at [EDITED_ORIGINAL_MAX_SIDE]. */
        const val EDITED_WIDTH = 3072
        const val EDITED_HEIGHT = 4096

        const val ITERATIONS = 5
        const val REST_MILLIS = 1_000L
        const val SAMPLE_MILLIS = 10L
    }
}
