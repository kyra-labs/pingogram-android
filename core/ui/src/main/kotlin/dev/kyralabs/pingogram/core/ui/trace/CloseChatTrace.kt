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

    /** Around the list's lifecycle going from CREATED to RESUMED as Back uncovers it, its collectors starting inside. */
    const val LIST_RESUME = "closeChat.list.resume"

    /** The chat list's state recomputed from nothing: from its upstream starting again to its first value. */
    const val LIST_RECOMPUTE = "chats.uiState.recompute"

    /** The first frame that composes a chat list state other than the one held while the list was stopped. */
    const val LIST_FIRST_STATE = "closeChat.list.firstState"

    /** The frame whose composition shows the floating navigation bar again. */
    const val NAV_BAR_SHOW = "closeChat.navBar.show"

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

    /** Marks [name] on the main thread, as a section of no length: when something happened, in the frame it did. */
    fun mark(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        Trace.beginSection(name)
        Trace.endSection()
    }

    /** One conversation closes at a time, so one cookie. */
    private const val COOKIE = 0
}
