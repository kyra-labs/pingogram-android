package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import android.os.Trace

/**
 * The trace section `openMessageMenu` (`docs/PERFORMANCE.md` §9): from the release of the tap on a message ([begin],
 * `feature:chat`'s `bubbleTaps`), so with the wait for a second tap, until the first frame that shows anything of its
 * menu has been drawn ([end]). An async section, as it spans frames; `MessageMenuOpenBenchmark` measures it. It costs a
 * check of the API level while no trace records the app. Main thread only.
 */
object MessageMenuTrace {
    const val SECTION = "openMessageMenu"

    /** A message was tapped, and its menu does not show yet. */
    private var opening = false

    /** A message was tapped; a tap still waiting for its menu is given up (its section ends here). */
    fun begin() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (opening) Trace.endAsyncSection(SECTION, COOKIE)
        opening = true
        Trace.beginAsyncSection(SECTION, COOKIE)
    }

    /** The menu has been drawn, or the tap opens none after all; once per [begin], and nothing without one. */
    fun end() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !opening) return
        opening = false
        Trace.endAsyncSection(SECTION, COOKIE)
    }

    /** One menu opens at a time, so one cookie. */
    private const val COOKIE = 0
}
