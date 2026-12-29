package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyralabs.pingogram.core.testing.FakeChatLockRepository
import dev.kyralabs.pingogram.feature.chat.ui.kept.ConversationPlace
import dev.kyralabs.pingogram.feature.chat.ui.kept.KeptConversationViewModel
import dev.kyralabs.pingogram.feature.chat.ui.kept.LeftConversationCheck
import dev.kyralabs.pingogram.feature.chat.ui.kept.rememberKeptConversation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class ConversationViewModelStoreOwnerTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf(true)
    private var animating by mutableStateOf(false)
    private var generation by mutableIntStateOf(0)
    private val probes = mutableListOf<Probe>()
    private var disposals = 0

    @After
    fun resumeChoreographer() {
        ShadowChoreographer.setPaused(false)
    }

    @Test
    fun `its view models are cleared after the frame that disposes of it, outside of any frame`() {
        setContent()
        val probe = probes.single()

        composeRule.mainClock.autoAdvance = false
        hide()
        assertEquals("Cleared in the frame that disposed of it", null, probe.clearedInFrame)

        runMessages()
        assertEquals("Not cleared after the frame, or cleared in one", false, probe.clearedInFrame)
    }

    @Test
    fun `while a frame is due, the clearing waits for a frame after which none is`() {
        animating = true
        setContent(idle = false)
        val probe = probes.single()

        hide()
        frames(WAITING_FRAMES)
        assertEquals("Cleared while frames were due", null, probe.clearedInFrame)

        animate(false)
        frames(2)
        assertEquals("Not cleared once no frame was due, or cleared in one", false, probe.clearedInFrame)
    }

    @Test
    fun `with frames due all along, the clearing runs by its deadline, still outside of any frame`() {
        animating = true
        setContent(idle = false)
        val probe = probes.single()

        hide()
        frames(DEADLINE_FRAMES)

        assertEquals("Not cleared by the deadline, or cleared in a frame", false, probe.clearedInFrame)
    }

    @Test
    fun `disposed of on a configuration change, its view models are kept`() {
        val lifecycle = TestLifecycle()
        setContent(lifecycle)
        val probe = probes.single()

        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.DESTROYED }
        shown = false
        composeRule.waitForIdle()

        assertEquals("Cleared on a configuration change", null, probe.clearedInFrame)
    }

    @Test
    fun `restored with its saved state while the clearing waits, it keeps its view models`() {
        animating = true
        setContent(idle = false)
        val probe = probes.single()

        hide()
        frames(2)
        show(true)
        frames(WAITING_FRAMES)

        assertSame("Restored with new view models", probe, probes.last())
        assertEquals("Cleared, though restored", null, probe.clearedInFrame)
    }

    @Test
    fun `shown again, it gets view models of its own, and the old ones are cleared`() {
        setContent()
        val first = probes.single()

        generation++
        composeRule.waitForIdle()

        assertNotSame("Shown again with the old view models", first, probes.last())
        assertEquals("The old view models not cleared, or cleared in a frame", false, first.clearedInFrame)
        assertTrue("The new view models cleared", probes.last().clearedInFrame == null)
    }

    @Test
    fun `covered by the photo editor, its view models are kept, and are its own again once it is back`() {
        val lifecycle = TestLifecycle()
        setContent(lifecycle)
        val probe = probes.single()

        cover(lifecycle)
        assertEquals("Cleared while covered", null, probe.clearedInFrame)
        uncover(lifecycle)
        assertSame("Back with new view models", probe, probes.last())
        assertEquals("Cleared once back", null, probe.clearedInFrame)

        shown = false
        composeRule.waitForIdle()
        assertEquals("Not cleared once it left for good, or cleared in a frame", false, probe.clearedInFrame)
    }

    @Test
    fun `covered by the photo editor, view models its screen no longer shows are cleared once it is back`() {
        val lifecycle = TestLifecycle()
        setContent(lifecycle)
        val first = probes.single()

        cover(lifecycle)
        generation++
        uncover(lifecycle)

        assertNotSame("Another conversation with the old view models", first, probes.last())
        assertEquals("The old view models not cleared, or cleared in a frame", false, first.clearedInFrame)
        assertEquals("The new view models cleared", null, probes.last().clearedInFrame)
    }

    @Test
    fun `shown under the photo editor by a back swipe that is cancelled, its view models are kept until it is back`() {
        val lifecycle = TestLifecycle()
        setContent(lifecycle)
        val probe = probes.single()
        cover(lifecycle)

        repeat(2) {
            peek(lifecycle)
            assertEquals("Cleared by a cancelled back swipe", null, probe.clearedInFrame)
        }
        uncover(lifecycle)
        assertSame("Back with new view models", probe, probes.last())
        assertEquals("Cleared once back", null, probe.clearedInFrame)

        close(lifecycle)
        assertEquals("Not cleared once it left for good, or cleared in a frame", false, probe.clearedInFrame)
    }

    @Test
    fun `after a cancelled back swipe, view models its screen no longer shows are cleared once it is back`() {
        val lifecycle = TestLifecycle()
        setContent(lifecycle)
        val first = probes.single()
        cover(lifecycle)
        peek(lifecycle)

        generation++
        uncover(lifecycle)

        assertNotSame("Another conversation with the old view models", first, probes.last())
        assertEquals("The old view models not cleared, or cleared in a frame", false, first.clearedInFrame)
        assertEquals("The new view models cleared", null, probes.last().clearedInFrame)
    }

    @Test
    fun `left after a photo editor that closed before covering it, its view models are cleared`() {
        setContent(TestLifecycle())
        composeRule.runOnIdle { keepConversationsWhileCovered() }

        shown = false
        composeRule.waitForIdle()

        assertEquals("Not cleared, or cleared in a frame", false, probes.single().clearedInFrame)
    }

    @Test
    fun `closed over the list after a photo editor that closed before covering it, its view models are cleared`() {
        val lifecycle = TestLifecycle()
        setContent(lifecycle)

        composeRule.runOnIdle {
            keepConversationsWhileCovered()
            lifecycle.registry.currentState = Lifecycle.State.STARTED
        }
        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.RESUMED }
        close(lifecycle)

        assertEquals("Not cleared, or cleared in a frame", false, probes.single().clearedInFrame)
    }

    private fun setContent(
        lifecycle: LifecycleOwner? = null,
        idle: Boolean = true,
    ) {
        // With an animation running, Compose is never idle: frames are then run one by one.
        composeRule.mainClock.autoAdvance = idle
        composeRule.setContent {
            if (lifecycle == null) {
                Content()
            } else {
                CompositionLocalProvider(LocalLifecycleOwner provides lifecycle) { Content() }
            }
        }
        if (idle) {
            composeRule.waitForIdle()
        } else {
            // The Choreographer's frames then come with the clock, as the composition's do, not at once on their own.
            ShadowChoreographer.setPaused(true)
            frames(1)
        }
    }

    /** The content, in a saveable state holder as a conversation's tabs and panes keep their saved state. */
    @Composable
    private fun Content() {
        if (animating) LaunchedEffect(Unit) { while (true) withFrameNanos { } }
        val holder = rememberSaveableStateHolder()
        val kept = rememberKeptConversation(viewModel(key = "kept") { kept(createSavedStateHandle()) })
        SideEffect { kept.show(PLACE) }
        if (shown) {
            holder.SaveableStateProvider(generation) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides rememberConversationViewModelStoreOwner(kept, PLACE),
                ) {
                    val probe = viewModel { Probe() }
                    if (probes.lastOrNull() !== probe) probes += probe
                    DisposableEffect(Unit) { onDispose { disposals++ } }
                }
            }
        }
    }

    private fun kept(savedState: SavedStateHandle): KeptConversationViewModel {
        val check = LeftConversationCheck(FakeChatRepository(), FakeChatLockRepository(), FakeUserRepository(), 0)
        return KeptConversationViewModel(savedState, FakeAttachmentRepository(), check)
    }

    /** Hides the content, frame by frame until the frame that disposes of it has run, and no further. */
    private fun hide() {
        val probe = probes.last()
        show(false)
        repeat(HIDING_FRAMES) {
            if (disposals > 0) return
            composeRule.mainClock.advanceTimeByFrame()
        }
        check(disposals > 0) { "Not disposed of within $HIDING_FRAMES frames" }
        check(probe.clearedInFrame != true) { "Cleared in the frame that disposed of it" }
    }

    /** The photo editor opens over the content, whose entry it stops and whose composition it then disposes of. */
    private fun cover(lifecycle: TestLifecycle) {
        composeRule.runOnIdle { keepConversationsWhileCovered() }
        close(lifecycle)
    }

    private fun uncover(lifecycle: TestLifecycle) {
        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.STARTED }
        shown = true
        composeRule.waitForIdle()
        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.RESUMED }
        composeRule.waitForIdle()
    }

    /** A back swipe from the photo editor, which shows the content under it, is cancelled. */
    private fun peek(lifecycle: TestLifecycle) {
        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.STARTED }
        shown = true
        composeRule.waitForIdle()
        close(lifecycle)
    }

    /** Disposes of the content held at CREATED, as a conversation closed over the list is, or one covered again. */
    private fun close(lifecycle: TestLifecycle) {
        composeRule.runOnIdle { lifecycle.registry.currentState = Lifecycle.State.CREATED }
        shown = false
        composeRule.waitForIdle()
    }

    private fun show(shown: Boolean) {
        this.shown = shown
        Snapshot.sendApplyNotifications()
    }

    private fun animate(animating: Boolean) {
        this.animating = animating
        Snapshot.sendApplyNotifications()
    }

    /** Runs [count] frames, and the main thread's messages between them: the Choreographer's frames and posts. */
    private fun frames(count: Int) {
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MILLIS))
        }
    }

    private fun runMessages() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Remembers whether it was cleared in a frame: in Compose's (the recomposer's) or the Choreographer's. */
    private class Probe : ViewModel() {
        var clearedInFrame: Boolean? = null

        init {
            addCloseable {
                assertFalse("Cleared twice", clearedInFrame != null)
                clearedInFrame =
                    Thread.currentThread().stackTrace.any {
                        it.className.startsWith("androidx.compose.runtime.Recomposer") ||
                            (it.className == "android.view.Choreographer" && it.methodName == "doFrame")
                    }
            }
        }
    }

    private class TestLifecycle : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private companion object {
        val PLACE = ConversationPlace(chatId = 1, spot = "")

        /** Enough for a change of state to reach the composition and dispose of what it hides. */
        const val HIDING_FRAMES = 3

        const val FRAME_MILLIS = 16L

        /** Well short of the clearing's deadline, at 16 ms a frame. */
        const val WAITING_FRAMES = 20

        /** Past the clearing's deadline of 1 s, at 16 ms a frame. */
        const val DEADLINE_FRAMES = 70
    }
}
