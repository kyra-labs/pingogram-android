package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import android.os.Trace

/**
 * The trace section `openPhotoEditor` (`docs/adr/0054-photo-editor.md` §6): from the tap on "Edit" in the attach
 * preview ([begin], `feature:chat`) until the photo editor has drawn the photo ([end], `feature:media`). An async
 * section, as it spans frames; `PhotoEditorBenchmark` measures it. It costs a check of the API level while no trace
 * records the app. Main thread only.
 */
object PhotoEditorTrace {
    const val SECTION = "openPhotoEditor"

    /** "Edit" was tapped and the photo is not drawn yet. */
    private var opening = false

    /** "Edit" was tapped; an opening still waiting for its photo is given up (its section ends here). */
    fun begin() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (opening) Trace.endAsyncSection(SECTION, COOKIE)
        opening = true
        Trace.beginAsyncSection(SECTION, COOKIE)
    }

    /** The editor has drawn the photo; once per [begin]. */
    fun end() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !opening) return
        opening = false
        Trace.endAsyncSection(SECTION, COOKIE)
    }

    /** One editor opens at a time, so one cookie. */
    private const val COOKIE = 0
}
