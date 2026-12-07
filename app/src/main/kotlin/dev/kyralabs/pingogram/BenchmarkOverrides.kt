package dev.kyralabs.pingogram

import android.content.Intent

/**
 * What the benchmarks (`:benchmark`) turn off for an A/B, through the intent that starts the app: read only in the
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
     * Whether [intent] asks for the inline GIFs off ([NO_INLINE_GIFS]); read only behind the benchmarks' build
     * flag.
     */
    fun noInlineGifs(intent: Intent?): Boolean = intent?.getBooleanExtra(NO_INLINE_GIFS, false) == true
}
