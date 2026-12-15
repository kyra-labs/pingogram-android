package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.traceprocessor.TraceProcessor

/**
 * The App Summary of `dumpsys meminfo`, the reading `docs/RELEASE.md` takes by hand, as metrics: the measure block
 * reads it with [read], and Macrobenchmark collects it with the iteration's other metrics. Macrobenchmark computes an
 * iteration's metrics right after that iteration's trace, so each reading lands in its own iteration; the trace itself
 * is not queried.
 */
@OptIn(ExperimentalMetricApi::class)
internal class MeminfoMetric : TraceMetric() {
    private val readings = ArrayDeque<List<Measurement>>()

    /** Keeps the App Summary of [dumpsys], the output of `dumpsys meminfo <package>`, for this iteration. */
    fun read(dumpsys: String) {
        readings.addLast(
            AppSummary.read(dumpsys).map { (metric, kb) -> Measurement(metric, kb.toDouble()) },
        )
    }

    override fun getMeasurements(
        captureInfo: CaptureInfo,
        traceSession: TraceProcessor.Session,
    ): List<Measurement> =
        checkNotNull(readings.removeFirstOrNull()) { "No dumpsys meminfo was read in this iteration" }
}

internal object AppSummary {
    /**
     * Each metric and the App Summary row it is read from, in kB: a row's PSS, or the TOTAL line's PSS, RSS and swap
     * PSS.
     */
    private val rows =
        listOf(
            "meminfoTotalPssKb" to "TOTAL PSS:",
            "meminfoTotalRssKb" to "TOTAL RSS:",
            "meminfoTotalSwapPssKb" to "TOTAL SWAP PSS:",
            "meminfoJavaHeapPssKb" to "Java Heap:",
            "meminfoNativeHeapPssKb" to "Native Heap:",
            "meminfoCodePssKb" to "Code:",
            "meminfoGraphicsPssKb" to "Graphics:",
            "meminfoSystemPssKb" to "System:",
        )

    /** Each metric's value in [dumpsys]; fails, naming the row, when the App Summary or one of its rows is missing. */
    fun read(dumpsys: String): List<Pair<String, Long>> {
        val summary = dumpsys.substringAfter("App Summary", missingDelimiterValue = "")
        check(summary.isNotEmpty()) { "dumpsys meminfo printed no App Summary:\n$dumpsys" }
        return rows.map { (metric, row) ->
            val kb =
                Regex(Regex.escape(row) + """\s+(\d+)""")
                    .find(summary)
                    ?.groupValues
                    ?.get(1)
                    ?.toLong()
                    ?: error("dumpsys meminfo's App Summary has no \"$row\" row:\n$summary")
            metric to kb
        }
    }
}
