package dev.kyralabs.pingogram.benchmark

import android.content.Intent
import androidx.benchmark.macro.MacrobenchmarkScope

/** applicationId of the `:app` builds under test (`benchmarkRelease`, `nonMinifiedRelease`), which have no suffix. */
internal const val TARGET_PACKAGE = "dev.kyralabs.pingogram"

/**
 * Starts the app as its launcher icon does, with what [intent] adds, and waits for its first frame. Every benchmark and
 * the Baseline Profile generator start it here alone (`:app`'s `BenchmarkOverridesTest` checks that), so that none
 * measures the holidays' snow ([NO_HOLIDAY_SNOW]).
 */
internal fun MacrobenchmarkScope.startApp(intent: (Intent) -> Unit = {}) {
    startActivityAndWait {
        it.putExtra(NO_HOLIDAY_SNOW, true)
        intent(it)
    }
}

/**
 * The launch extra that turns the GIFs in a conversation's bubbles off, honoured only by the builds the benchmarks run
 * (`benchmarkRelease`, `nonMinifiedRelease`): the app's `BenchmarkOverrides.NO_INLINE_GIFS`, which a test module cannot
 * reach, under the same name.
 */
internal const val NO_INLINE_GIFS = "dev.kyralabs.pingogram.benchmark.NO_INLINE_GIFS"

/**
 * The launch extra that holds back the snow that falls in the Chats header in the holidays, honoured as
 * [NO_INLINE_GIFS] is: the app's `BenchmarkOverrides.NO_HOLIDAY_SNOW`.
 */
private const val NO_HOLIDAY_SNOW = "dev.kyralabs.pingogram.benchmark.NO_HOLIDAY_SNOW"
