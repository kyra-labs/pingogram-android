package dev.kyralabs.pingogram.feature.chat.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import java.util.UUID

/**
 * A [ViewModelStoreOwner] of the caller's own, kept across configuration changes, as `rememberViewModelStoreOwner`,
 * whose view models are cleared once it leaves the composition for good, but not in the frame that disposes of it:
 * in a main-thread message of their own after that frame, once no Compose frame is due, [CLEAR_DEADLINE_MILLIS]
 * after it at the latest (`docs/adr/0049-chat-list-under-the-conversation.md`, step 8b).
 */
@Composable
internal fun rememberConversationViewModelStoreOwner(): ViewModelStoreOwner {
    val parent = checkNotNull(LocalViewModelStoreOwner.current) { "No ViewModelStoreOwner for the conversation" }
    val savedState = LocalSavedStateRegistryOwner.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val providerKey = currentCompositeKeyHashCode
    // Its own key, so a pane showing the same content again never gets a store still waiting to be cleared.
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val store =
        remember(parent, providerKey, key, lifecycle) {
            val defaults = parent as? HasDefaultViewModelProviderFactory
            val factory = defaults?.defaultViewModelProviderFactory ?: ViewModelProvider.NewInstanceFactory()
            val provider =
                ViewModelStoreProvider(
                    parentOwner = parent,
                    parentKey = providerKey,
                    defaultCreationExtras = defaults?.defaultViewModelCreationExtras ?: CreationExtras.Empty,
                    defaultFactory = factory,
                )
            LaterClearedStore(provider, key, lifecycle)
        }
    return remember(store, savedState) { store.provider.getOrCreateOwner(store.key, savedState) }
}

/**
 * The store of [key] in [provider], cleared after it leaves the composition while [lifecycle] is at least CREATED,
 * as `rememberViewModelStoreOwner` does, in [ClearWhenNoFrameIsDue]; never on a configuration change (DESTROYED).
 */
private class LaterClearedStore(
    val provider: ViewModelStoreProvider,
    val key: String,
    private val lifecycle: Lifecycle,
) : RememberObserver {
    override fun onRemembered() {
        heldKeys += key
    }

    override fun onForgotten() {
        heldKeys -= key
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            val deadline = SystemClock.uptimeMillis() + CLEAR_DEADLINE_MILLIS
            mainThread.post(ClearWhenNoFrameIsDue(provider, key, deadline))
        }
    }

    override fun onAbandoned() = Unit
}

/**
 * Clears the store of [key] in a main-thread message, outside any frame: at once while no Compose frame is due
 * (no [Recomposer] has pending work: composition, effects or animations waiting for one), else after the next frame,
 * again, until [deadline]. A store held again by then, restored with saved state, is kept.
 */
private class ClearWhenNoFrameIsDue(
    private val provider: ViewModelStoreProvider,
    private val key: String,
    private val deadline: Long,
) : Runnable,
    Choreographer.FrameCallback {
    override fun run() {
        if (key in heldKeys) return
        val frameDue = Recomposer.runningRecomposers.value.any { it.hasPendingWork }
        if (frameDue && SystemClock.uptimeMillis() < deadline) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            TeardownTrace.section(CLEAR_SECTION) { provider.clearKey(key) }
        }
    }

    /** The frame due has run: try again in a message after it. */
    override fun doFrame(frameTimeNanos: Long) {
        mainThread.post(this)
    }
}

/** The keys of the stores in the composition. Main thread only; their keys are random, so one set serves all. */
private val heldKeys = HashSet<String>()

private val mainThread by lazy { Handler(Looper.getMainLooper()) }

/** The trace section of the clearing, what step 8 measured inside the teardown's frame. */
private const val CLEAR_SECTION = "chat.viewModels.clear"

/**
 * The longest the clearing waits for no frame to be due, after the frame that disposed of the store: with an animation
 * running all along (an animated emoji in the chat list), it still runs, within 4 s of Back (the teardown within 3).
 */
private const val CLEAR_DEADLINE_MILLIS = 1_000L
