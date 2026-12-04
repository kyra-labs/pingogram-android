package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import android.os.Trace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

/**
 * Trace sections naming what closing a conversation tears down on the main thread
 * (`docs/adr/0049-chat-list-under-the-conversation.md`, step 8): [section] around a call, [tracedDisposal] around
 * composables. Sync sections, main thread only, from Android 10 as the app's other sections; while no trace records
 * the app, each costs a check of whether one does.
 */
object TeardownTrace {
    /** Whether sections are written: from Android 10, so never in unit tests on the JVM, whose API level reads 0. */
    @PublishedApi
    internal val traced = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** [block], traced as [name]. */
    inline fun <T> section(
        name: String,
        block: () -> T,
    ): T {
        if (!traced) return block()
        Trace.beginSection(name)
        try {
            return block()
        } finally {
            Trace.endSection()
        }
    }
}

/**
 * [content], with what it runs as it leaves the composition traced as [name]: its effects' `onDispose`, its remembered
 * observers' `onForgotten`, its nodes' release and its lists' items. Compose runs these in the reverse of their order
 * in the composition, so the effect after [content] begins the section and the one before it ends it.
 */
@Composable
fun <T> tracedDisposal(
    name: String,
    content: @Composable () -> T,
): T {
    val section = remember(name) { DisposalSection(name) }
    DisposableEffect(section) { onDispose(section::end) }
    val value = content()
    DisposableEffect(section) { onDispose(section::begin) }
    return value
}

/** One disposal's section: begun once, then ended once; never begun after it would have ended, so always balanced. */
private class DisposalSection(
    private val name: String,
) {
    private var state = State.Waiting

    fun begin() {
        if (state != State.Waiting || !TeardownTrace.traced) return
        state = State.Open
        Trace.beginSection(name)
    }

    fun end() {
        if (state == State.Open) Trace.endSection()
        state = State.Done
    }

    private enum class State { Waiting, Open, Done }
}
