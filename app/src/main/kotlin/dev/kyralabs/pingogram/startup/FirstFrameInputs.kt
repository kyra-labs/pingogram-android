package dev.kyralabs.pingogram.startup

import dev.kyralabs.pingogram.core.domain.repository.LockState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What `MainActivity`'s first frame with content waits for: the Appearance settings and the screen's privacy settings
 * ([FirstFrameSettings], null until read), the passcode lock ([LockState.Unknown] until read) and, before Android 13,
 * whether the activity is in the app's language. Each is kept per process, so an activity started in a process that
 * read them finds them [known] at once (`main.awaitSettings`, `docs/PERFORMANCE.md` §2).
 */
internal class FirstFrameInputs(
    private val appearance: StateFlow<Any?>,
    private val screenPrivacy: StateFlow<Any?>,
    private val lock: StateFlow<LockState>,
    private val languageApplied: StateFlow<Boolean>,
) {
    /** Whether all of them are known now. */
    val known: Boolean
        get() =
            appearance.value != null &&
                screenPrivacy.value != null &&
                lock.value != LockState.Unknown &&
                languageApplied.value

    /** Returns once all of them are known: at once, without suspending, where they already are. */
    suspend fun awaitKnown() {
        if (known) return
        combine(appearance, screenPrivacy, lock, languageApplied) { _, _, _, _ -> known }.first { it }
    }

    /** Runs [action] once all of them are known: here and now where they already are, else in [scope] later. */
    fun whenKnown(
        scope: CoroutineScope,
        action: () -> Unit,
    ) {
        if (known) {
            action()
        } else {
            scope.launch {
                awaitKnown()
                action()
            }
        }
    }
}
