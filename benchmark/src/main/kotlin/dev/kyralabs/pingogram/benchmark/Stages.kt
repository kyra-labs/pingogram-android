package dev.kyralabs.pingogram.benchmark

import android.os.SystemClock

/**
 * How long each stage of a frame takes, mean and worst in milliseconds, for [VideoStickerFramesProbe]; counted only
 * while [counting], so a warm-up loop leaves no trace. Used by one thread.
 */
internal class Stages {
    private val timings = linkedMapOf<String, Timings>()
    var counting = false

    /** Runs [block] and counts its duration under [stage]. */
    fun <T> time(
        stage: String,
        block: () -> T,
    ): T {
        val started = SystemClock.elapsedRealtimeNanos()
        val result = block()
        if (counting) timings.getOrPut(stage, ::Timings) += SystemClock.elapsedRealtimeNanos() - started
        return result
    }

    override fun toString(): String = timings.entries.joinToString("; ") { (stage, timing) -> "$stage $timing" }

    private class Timings {
        private var count = 0
        private var total = 0L
        private var worst = 0L

        operator fun plusAssign(nanos: Long) {
            count++
            total += nanos
            worst = maxOf(worst, nanos)
        }

        override fun toString(): String =
            "mean %.2f ms, worst %.2f ms over %d frames".format(
                total / count.coerceAtLeast(1) / NANOS_PER_MS,
                worst / NANOS_PER_MS,
                count,
            )
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000.0
    }
}
