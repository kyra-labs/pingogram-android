package dev.kyralabs.pingogram

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The benchmarks' launch extras turn the inline GIFs off and hold the holidays' snow back only when they ask for it,
 * and only the benchmarks' builds read them: the debug build these tests run on is not one (`HolidaySnowTest` starts it
 * with one). Every benchmark passes the snow's, by its source: `:benchmark` has no unit tests of its own.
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
    fun `the extra holds the snow back, and nothing else does`() {
        assertTrue(BenchmarkOverrides.noHolidaySnow(Intent().putExtra(BenchmarkOverrides.NO_HOLIDAY_SNOW, true)))

        assertFalse(BenchmarkOverrides.noHolidaySnow(null))
        assertFalse(BenchmarkOverrides.noHolidaySnow(Intent()))
        assertFalse(BenchmarkOverrides.noHolidaySnow(Intent().putExtra(BenchmarkOverrides.NO_HOLIDAY_SNOW, false)))
        assertFalse(BenchmarkOverrides.noHolidaySnow(Intent().putExtra(BenchmarkOverrides.NO_INLINE_GIFS, true)))
        assertFalse(BenchmarkOverrides.noInlineGifs(Intent().putExtra(BenchmarkOverrides.NO_HOLIDAY_SNOW, true)))
    }

    @Test
    fun `every benchmark starts the app through startApp, which holds the snow back by the app's name for it`() {
        val sources = File("../benchmark/src/main/kotlin").walk().filter { it.extension == "kt" }
        val startApp = sources.single { it.name == "TargetApp.kt" }.readText()

        val others = sources.filter { it.name != "TargetApp.kt" && "startActivityAndWait" in it.readText() }
        assertEquals(emptyList<String>(), others.map { it.name }.toList())
        assertTrue("it.putExtra(NO_HOLIDAY_SNOW, true)" in startApp)
        listOf(BenchmarkOverrides.NO_HOLIDAY_SNOW, BenchmarkOverrides.NO_INLINE_GIFS)
            .forEach { assertTrue(it, "= \"$it\"" in startApp) }
    }

    @Test
    fun `a build other than the benchmarks' reads no override`() {
        assertFalse(BuildConfig.BENCHMARK_OVERRIDES)
    }
}
