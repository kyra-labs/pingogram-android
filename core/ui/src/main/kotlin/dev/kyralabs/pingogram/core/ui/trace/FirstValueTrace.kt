package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import android.os.Trace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicInteger

/**
 * This flow, with each collection of it traced as [name] from its start to its first value: an async section, as the
 * value may come frames later and from another thread. Put before a `stateIn` or `shareIn`, it shows when their
 * upstream starts again and how long its first value takes. While no trace records the app, it costs a check.
 */
fun <T> Flow<T>.tracedUntilFirstValue(name: String): Flow<T> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return this
    return untilFirstValue(
        begin = { Trace.beginAsyncSection(name, it) },
        end = { Trace.endAsyncSection(name, it) },
    )
}

/**
 * This flow, calling [begin] as each collection starts and [end] with the same cookie at its first value, or as it
 * ends without one (cancelled, failed or empty): once each per collection, so every section is closed.
 */
internal fun <T> Flow<T>.untilFirstValue(
    begin: (cookie: Int) -> Unit,
    end: (cookie: Int) -> Unit,
): Flow<T> =
    flow {
        val cookie = nextCookie.getAndIncrement()
        var open = true
        begin(cookie)
        try {
            collect { value ->
                if (open) {
                    open = false
                    end(cookie)
                }
                emit(value)
            }
        } finally {
            if (open) end(cookie)
        }
    }

/** Collections may start on any thread, and two at once must not share a section. */
private val nextCookie = AtomicInteger()
