package dev.kyralabs.pingogram.benchmark

import android.content.Intent
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Frame times while the chat list scrolls, the scroll budget in `docs/PERFORMANCE.md` §1. Needs a signed-in app on the
 * device (§9). Each iteration's setup starts the app cold ([coldStart]), so it begins on the chat list whatever the
 * last one left open.
 *
 * `CompilationNone` is a fresh install with nothing precompiled; `BaselineProfile` is what users get from the shipped
 * Baseline Profile, so it fails until one has been generated.
 */
@RunWith(AndroidJUnit4::class)
class ChatListScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun scrollCompilationNone() = scroll(CompilationMode.None())

    @Test
    fun scrollBaselineProfile() = scroll(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun scroll(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                coldStart()
                waitForChatList()
            },
        ) {
            scrollChatList()
        }
    }
}

/**
 * Frame times while a conversation scrolls through its history, the conversation budget in `docs/PERFORMANCE.md` §1.
 * It scrolls Saved Messages, the one chat the benchmarks open (opening a chat marks its messages as read), so give it
 * a few screens of messages with media for numbers that mean something. Needs a signed-in app on the device (§9).
 */
@RunWith(AndroidJUnit4::class)
class ConversationScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun scrollCompilationNone() = scroll(CompilationMode.None())

    @Test
    fun scrollBaselineProfile() = scroll(CompilationMode.Partial(BaselineProfileMode.Require))

    /**
     * [scrollBaselineProfile] with the GIFs in the bubbles off, and nothing else ([NO_INLINE_GIFS]): the other arm of
     * an A/B of what playing them costs the scroll. Only the benchmarks' builds read the extra.
     */
    @Test
    fun scrollNoGifsBaselineProfile() = scroll(CompilationMode.Partial(BaselineProfileMode.Require), inlineGifs = false)

    private fun scroll(
        compilationMode: CompilationMode,
        inlineGifs: Boolean = true,
    ) {
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                coldStart { if (!inlineGifs) it.putExtra(NO_INLINE_GIFS, true) }
                openSavedMessages()
                showAllSavedMessages()
            },
        ) {
            scrollConversation()
        }
    }
}

/**
 * Frame times while the Bookmarks page's cards scroll (`docs/DESIGN_SYSTEM.md` §6 "Bookmarks"). It opens the page
 * through Saved Messages' card, which shows once a message is bookmarked: bookmark a few screens of messages first,
 * some with notes and tags. Needs a signed-in app on the device (`docs/PERFORMANCE.md` §9).
 */
@RunWith(AndroidJUnit4::class)
class BookmarksScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun scrollCompilationNone() = scroll(CompilationMode.None())

    @Test
    fun scrollBaselineProfile() = scroll(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun scroll(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = compilationMode,
            iterations = ITERATIONS,
            setupBlock = {
                coldStart()
                openBookmarks(BOOKMARKS_CARD_WAIT_MS)
                    ?: screenMissing("Saved Messages shows no Bookmarks card. Bookmark a few messages first.")
            },
        ) {
            scrollBookmarks()
        }
    }
}

/**
 * Starts the app cold in a setup block: kills it, then starts the launcher activity, its intent set by [intent]. Not
 * `StartupMode.COLD`: with a startup mode, Macrobenchmark kills the process again after the setup block, so the
 * measured block would find the app gone (no chat list, or a stale message list).
 */
internal fun MacrobenchmarkScope.coldStart(intent: (Intent) -> Unit = {}) {
    killProcess()
    pressHome()
    startActivityAndWait(intent)
}

/**
 * The launch extra that turns the GIFs in a conversation's bubbles off, honoured only by the builds the benchmarks run
 * (`benchmarkRelease`, `nonMinifiedRelease`): the app's `BenchmarkOverrides.NO_INLINE_GIFS`, which a test module cannot
 * reach, under the same name.
 */
internal const val NO_INLINE_GIFS = "dev.kyralabs.pingogram.benchmark.NO_INLINE_GIFS"

private const val ITERATIONS = 5
