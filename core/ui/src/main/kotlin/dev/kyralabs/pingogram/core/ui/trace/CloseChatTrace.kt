package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import android.os.Trace

/**
 * The trace section `closeChat` (`docs/adr/0049-chat-list-under-the-conversation.md`, Measurement): from Back closing
 * the conversation over the chat list ([begin], once the back press or gesture is committed) until the first frame
 * that places the list again has been drawn ([end]), both in `:app`'s `ChatOverList`. An async section, as it spans
 * frames; `CloseChatBenchmark` measures it. It costs a check of the API level while no trace records the app. Main
 * thread only.
 */
object CloseChatTrace {
    const val SECTION = "closeChat"

    /** The section around the closed conversation's disposal, after the way back's last frame ([tracedDisposal]). */
    const val TEARDOWN = "closeChat.teardown"

    /** Whether a close is being traced. */
    private var closing = false

    /** Back closed the conversation over the list; a close still being traced is given up (its section ends here). */
    fun begin() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (closing) Trace.endAsyncSection(SECTION, COOKIE)
        closing = true
        Trace.beginAsyncSection(SECTION, COOKIE)
    }

    /** The chat list has been drawn again; once per [begin], and nothing without one. */
    fun end() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !closing) return
        closing = false
        Trace.endAsyncSection(SECTION, COOKIE)
    }

    /** One conversation closes at a time, so one cookie. */
    private const val COOKIE = 0
}
