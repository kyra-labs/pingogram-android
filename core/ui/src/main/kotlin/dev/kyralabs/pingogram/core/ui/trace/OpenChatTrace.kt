package dev.kyralabs.pingogram.core.ui.trace

import android.os.Build
import android.os.Trace
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * The trace section `openChat` (`docs/PERFORMANCE.md` §1, "Open chat ≤ 150 ms"): from a tap on a chat in the chat list
 * ([begin], `:app`) until the conversation has drawn its first messages ([end], `feature:chat`). An async section, as
 * it spans frames; `OpenChatBenchmark` measures it, and `tools/perfetto/startup.sql` lists it. The steps inside it are
 * named by the other constants (`docs/PERFORMANCE.md` §9): sections ([section]), async steps ([beginStep]) and
 * marks ([mark], [MarkWhen]). Each costs a check of the API level while no trace records the app. Main thread only.
 */
object OpenChatTrace {
    const val SECTION = "openChat"

    /** Async: from the tap until the chat opens, while the tap waits for its messages to be read ahead. */
    const val PREFETCH_WAIT = "openChat.prefetchWait"

    /** Async: the conversation's pane coming in over the chat list, until it settles. */
    const val ENTER = "openChat.enter"

    /** Mark: what the chat opens as (a conversation, Saved Messages, a forum's topics) is known. */
    const val OPENING_RESOLVE = "chat.opening.resolve"

    /** Section: Saved Messages' own view models made. */
    const val SAVED_VIEW_MODELS = "saved.viewModels"

    /** Async: the conversation's view models made, [CHAT_VIEW_MODEL] among them; a step, as they are several values. */
    const val VIEW_MODELS = "chat.viewModels"

    /** Section: the conversation's main view model made. */
    const val CHAT_VIEW_MODEL = "chat.vm.chat"

    /** Section: what the main view model starts on the main thread once its first frame is done. */
    const val VM_START = "chat.vm.start"

    /** Async: from the conversation's state starting to its first value. */
    const val UI_STATE_FIRST = "chat.uiState.first"

    /** Mark: the first composition of the conversation past its loading state. */
    const val CONTENT_FIRST = "chat.content.first"

    /** Section: each measure of the message list, which composes the messages it brings in. */
    const val MESSAGES_MEASURE = "chat.messages.measure"

    /** Section: a bubble's text built (not found in the kept texts). */
    const val BUBBLE_ANNOTATE = "chat.bubble.annotate"

    /** Mark: the conversation's GIFs ready, recomposing what reads them. */
    const val GIFS_READY = "chat.gifs.ready"

    /** Mark: the colors of the chat's wallpaper take the theme's place. */
    const val THEME_SCHEME = "chat.theme.scheme"

    /** Mark: Saved Messages' tabs first composed. */
    const val SAVED_TABS_FIRST = "saved.tabs.first"

    /** Async: Saved Messages' tabs growing in, until they settle. */
    const val SAVED_TABS_GROW = "saved.tabs.grow"

    /** The chat whose opening is being traced, null when none is. */
    private var opening: Long? = null

    /** The async steps open now, by name. */
    private val openSteps = mutableSetOf<String>()

    /** Chat [chatId] was tapped; a chat still opening is given up (its section ends here). */
    fun begin(chatId: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (opening != null) Trace.endAsyncSection(SECTION, COOKIE)
        opening = chatId
        Trace.beginAsyncSection(SECTION, COOKIE)
    }

    /** Chat [chatId]'s conversation has drawn its first messages, or its empty or error state; once per [begin]. */
    fun end(chatId: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || opening != chatId) return
        opening = null
        Trace.endAsyncSection(SECTION, COOKIE)
    }

    /** [block], traced as [name], a section of the thread's own. */
    inline fun <T> section(
        name: String,
        block: () -> T,
    ): T = TeardownTrace.section(name, block)

    /** A zero-length section [name], marking a moment on the thread's track. */
    fun mark(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        Trace.beginSection(name)
        Trace.endSection()
    }

    /** Async step [name] begins; one of that name still open ends here, so one of each name runs at a time. */
    fun beginStep(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (!openSteps.add(name)) Trace.endAsyncSection(name, COOKIE)
        Trace.beginAsyncSection(name, COOKIE)
    }

    /** Async step [name] ends, if it is open. */
    fun endStep(name: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !openSteps.remove(name)) return
        Trace.endAsyncSection(name, COOKIE)
    }

    /** One of each section at a time, so one cookie. */
    private const val COOKIE = 0
}

/**
 * Marks [name] ([OpenChatTrace.mark]) in the composition where [condition] turns true: the first one if it is true
 * from the start, and again each time it turns true after being false.
 */
@Composable
fun MarkWhen(
    name: String,
    condition: Boolean,
) {
    // Kept, not state: what it held last, so a condition that stays true is marked once.
    val held = remember(name) { booleanArrayOf(false) }
    if (condition && !held[0]) OpenChatTrace.mark(name)
    held[0] = condition
}
