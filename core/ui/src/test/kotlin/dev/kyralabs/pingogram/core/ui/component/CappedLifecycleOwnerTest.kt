package dev.kyralabs.pingogram.core.ui.component

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [CappedLifecycleOwner]: its parent's lifecycle, no further than its cap, ending with its parent or its holder. */
@RunWith(RobolectricTestRunner::class)
class CappedLifecycleOwnerTest {
    private val parent =
        object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }

    private val owner = CappedLifecycleOwner(parent)

    @Test
    fun `follows its parent up to its cap, and back up once the cap lifts`() {
        parent.registry.currentState = Lifecycle.State.RESUMED
        owner.attach()
        val followed = owner.lifecycle.currentState

        owner.cap = Lifecycle.State.CREATED
        val capped = owner.lifecycle.currentState
        owner.cap = Lifecycle.State.RESUMED

        assertEquals(Lifecycle.State.RESUMED, followed)
        assertEquals(Lifecycle.State.CREATED, capped)
        assertEquals(Lifecycle.State.RESUMED, owner.lifecycle.currentState)
    }

    @Test
    fun `under its cap it follows its parent down and up`() {
        parent.registry.currentState = Lifecycle.State.RESUMED
        owner.cap = Lifecycle.State.STARTED
        owner.attach()

        parent.registry.currentState = Lifecycle.State.CREATED
        val parentStopped = owner.lifecycle.currentState
        parent.registry.currentState = Lifecycle.State.RESUMED

        assertEquals(Lifecycle.State.CREATED, parentStopped)
        assertEquals(Lifecycle.State.STARTED, owner.lifecycle.currentState)
    }

    @Test
    fun `ends with its parent, and when its holder leaves`() {
        parent.registry.currentState = Lifecycle.State.RESUMED
        owner.attach()
        val other = CappedLifecycleOwner(parent).apply { attach() }

        owner.detach()
        parent.registry.currentState = Lifecycle.State.DESTROYED

        assertEquals(Lifecycle.State.DESTROYED, owner.lifecycle.currentState)
        assertEquals(Lifecycle.State.DESTROYED, other.lifecycle.currentState)
    }
}
