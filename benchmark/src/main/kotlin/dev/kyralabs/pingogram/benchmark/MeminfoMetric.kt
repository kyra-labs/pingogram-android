package dev.kyralabs.pingogram.benchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.traceprocessor.TraceProcessor

/**
 * The figures of `dumpsys meminfo` ([Meminfo]), the reading `docs/RELEASE.md` takes by hand, as metrics: the measure
 * block reads it with [read], and Macrobenchmark collects it with the iteration's other metrics. Macrobenchmark
 * computes an iteration's metrics right after that iteration's trace, so each reading lands in its own iteration; the
 * trace itself is not queried.
 */
@OptIn(ExperimentalMetricApi::class)
internal class MeminfoMetric : TraceMetric() {
    private val readings = ArrayDeque<List<Measurement>>()

    /**
     * Keeps this iteration's figures: those of [dumpsys], the output of `dumpsys meminfo <package>`, and the Java heap
     * of [afterGc], the same read again after the garbage collection the first one caused.
     */
    fun read(
        dumpsys: String,
        afterGc: String,
    ) {
        val figures = Meminfo.read(dumpsys) + Meminfo.readJavaHeapAfterGc(afterGc)
        readings.addLast(figures.map { (metric, kb) -> Measurement(metric, kb.toDouble()) })
    }

    override fun getMeasurements(
        captureInfo: CaptureInfo,
        traceSession: TraceProcessor.Session,
    ): List<Measurement> =
        checkNotNull(readings.removeFirstOrNull()) { "No dumpsys meminfo was read in this iteration" }
}

/**
 * The figures of one `dumpsys meminfo <package>`, in kB: the App Summary's rows, the two rows of the table above it
 * that make up most of its Graphics (the window's buffers and the GPU driver's memory), and the total without Graphics,
 * which is budgeted (`docs/adr/0055-idle-chat-list-memory-budget.md`).
 */
internal object Meminfo {
    private const val APP_SUMMARY = "App Summary"
    private const val TOTAL_PSS = "meminfoTotalPssKb"
    private const val GRAPHICS_PSS = "meminfoGraphicsPssKb"
    private const val JAVA_HEAP_PSS = "meminfoJavaHeapPssKb"
    private const val JAVA_HEAP_AFTER_GC_PSS = "meminfoJavaHeapAfterGcPssKb"

    /** Each metric and the App Summary row it is read from: a row's PSS, or the TOTAL line's PSS, RSS and swap PSS. */
    private val summaryRows =
        listOf(
            TOTAL_PSS to "TOTAL PSS:",
            "meminfoTotalRssKb" to "TOTAL RSS:",
            "meminfoTotalSwapPssKb" to "TOTAL SWAP PSS:",
            JAVA_HEAP_PSS to "Java Heap:",
            "meminfoNativeHeapPssKb" to "Native Heap:",
            "meminfoCodePssKb" to "Code:",
            GRAPHICS_PSS to "Graphics:",
            "meminfoSystemPssKb" to "System:",
        )

    /** Each metric and the row of the table above the App Summary it is read from: its first column, the PSS. */
    private val tableRows =
        listOf(
            "meminfoEglMtrackPssKb" to "EGL mtrack",
            "meminfoGlMtrackPssKb" to "GL mtrack",
        )

    /** Each metric's value in [dumpsys]; fails, naming the row, when the App Summary or one of the rows is missing. */
    fun read(dumpsys: String): Map<String, Long> {
        val summary = dumpsys.substringAfter(APP_SUMMARY, missingDelimiterValue = "")
        check(summary.isNotEmpty()) { "dumpsys meminfo printed no App Summary:\n$dumpsys" }
        val table = dumpsys.substringBefore(APP_SUMMARY)
        val figures =
            summaryRows.associate { (metric, row) -> metric to summary.kb(row) } +
                tableRows.associate { (metric, row) -> metric to table.kb(row) }
        val withoutGraphics = figures.getValue(TOTAL_PSS) - figures.getValue(GRAPHICS_PSS)
        return figures + ("meminfoPssWithoutGraphicsKb" to withoutGraphics)
    }

    /** The Java heap of [dumpsys], read after a garbage collection, as a metric of its own. */
    fun readJavaHeapAfterGc(dumpsys: String): Map<String, Long> =
        mapOf(JAVA_HEAP_AFTER_GC_PSS to read(dumpsys).getValue(JAVA_HEAP_PSS))

    /** The first number after [row], a name on its own: "GL mtrack" is not the end of "EGL mtrack". */
    private fun String.kb(row: String): Long =
        Regex("""(?<!\S)""" + Regex.escape(row) + """\s+(\d+)""")
            .find(this)
            ?.groupValues
            ?.get(1)
            ?.toLong()
            ?: error("dumpsys meminfo has no \"$row\" row:\n$this")
}
