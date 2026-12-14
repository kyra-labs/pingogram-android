package dev.kyralabs.pingogram

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The benchmarks' launch extra turns the inline GIFs off only when it asks for it, and only the benchmarks' builds read
 * it: the debug build these tests run on is not one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BenchmarkOverridesTest {
    @Test
    fun `the extra turns the inline GIFs off`() {
        assertTrue(BenchmarkOverrides.noInlineGifs(Intent().putExtra(BenchmarkOverrides.NO_INLINE_GIFS, true)))
    }

    @Test
    fun `without the extra, or with it false, the inline GIFs stay on`() {
        assertFalse(BenchmarkOverrides.noInlineGifs(null))
        assertFalse(BenchmarkOverrides.noInlineGifs(Intent()))
        assertFalse(BenchmarkOverrides.noInlineGifs(Intent().putExtra(BenchmarkOverrides.NO_INLINE_GIFS, false)))
        assertFalse(BenchmarkOverrides.noInlineGifs(Intent().putExtra(BenchmarkOverrides.NO_INLINE_GIFS, "true")))
    }

    @Test
    fun `a build other than the benchmarks' reads no override`() {
        assertFalse(BuildConfig.BENCHMARK_OVERRIDES)
    }
}
