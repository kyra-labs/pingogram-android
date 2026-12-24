package dev.kyralabs.pingogram

import android.content.Intent

/**
 * What the benchmarks (`:benchmark`) turn off, through the intent that starts the app: read only in the
 * builds made for them, `benchmarkRelease` and `nonMinifiedRelease`, where [BuildConfig.BENCHMARK_OVERRIDES] is true.
 * In every other build that flag is a constant false around each read, so the read is compiled out and no intent can
 * turn anything off. Nothing here is a setting: it lasts as long as the activity the intent started.
 */
internal object BenchmarkOverrides {
    /**
     * Turns the GIFs that play in a conversation's bubbles off, as power saving's "Stop autoplay" would, and nothing
     * else: video stickers, the media viewer and the GIF panel play as before. `ConversationScrollBenchmark` passes it,
     * under the same name.
     */
    const val NO_INLINE_GIFS = "dev.kyralabs.pingogram.benchmark.NO_INLINE_GIFS"

    /**
     * Holds back the holidays' snow in the Chats header, whose frames would count in every start from 24 December to
     * 1 January. Every benchmark and the Baseline Profile generator pass it, under the same name; the same build
     * opened from the launcher has its snow.
     */
    const val NO_HOLIDAY_SNOW = "dev.kyralabs.pingogram.benchmark.NO_HOLIDAY_SNOW"

    /**
     * Whether [intent] asks for the inline GIFs off ([NO_INLINE_GIFS]); read only behind the benchmarks' build
     * flag.
     */
    fun noInlineGifs(intent: Intent?): Boolean = intent?.getBooleanExtra(NO_INLINE_GIFS, false) == true

    /** Whether [intent] asks for no snow ([NO_HOLIDAY_SNOW]); read only behind the benchmarks' build flag. */
    fun noHolidaySnow(intent: Intent?): Boolean = intent?.getBooleanExtra(NO_HOLIDAY_SNOW, false) == true
}
