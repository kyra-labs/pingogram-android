package dev.kyralabs.pingogram.core.ui.component

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/**
 * A lifecycle that follows [parent]'s but goes no further than [cap]: the covered layer's, held at CREATED while it is
 * covered. It ends with the composition that holds it ([detach]).
 */
internal class CappedLifecycleOwner(
    private val parent: LifecycleOwner,
) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    var cap: Lifecycle.State = Lifecycle.State.RESUMED
        set(value) {
            field = value
            follow()
        }

    private val observer = LifecycleEventObserver { _, _ -> follow() }

    fun attach() {
        parent.lifecycle.addObserver(observer)
        follow()
    }

    fun detach() {
        parent.lifecycle.removeObserver(observer)
        if (registry.currentState.isAtLeast(Lifecycle.State.CREATED)) registry.currentState = Lifecycle.State.DESTROYED
    }

    private fun follow() {
        val state = minOf(parent.lifecycle.currentState, cap)
        // A lifecycle that never reached CREATED cannot be destroyed; it is left as it is.
        if (state == Lifecycle.State.DESTROYED && registry.currentState == Lifecycle.State.INITIALIZED) return
        if (registry.currentState != Lifecycle.State.DESTROYED) registry.currentState = state
    }
}
