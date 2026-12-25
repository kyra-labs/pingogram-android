package dev.kyralabs.pingogram.feature.chats.ui.snow

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/** The process's lifecycle, which says when the app is opened, moved by hand; the app is in front at first. */
internal class AppInFront : LifecycleOwner {
    override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }

    fun leave() {
        lifecycle.currentState = Lifecycle.State.CREATED
    }

    fun open() {
        lifecycle.currentState = Lifecycle.State.RESUMED
    }
}
