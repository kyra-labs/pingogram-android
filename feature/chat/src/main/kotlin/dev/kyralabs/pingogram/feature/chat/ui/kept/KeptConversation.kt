package dev.kyralabs.pingogram.feature.chat.ui.kept

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import kotlinx.coroutines.Job

/**
 * The saved state of the conversation at [place], a registry of its own that its view models save into: restored from
 * [cameFrom] where the conversation is back, else empty. [KeptConversationViewModel] keeps what it holds.
 */
internal class KeptConversation(
    val place: ConversationPlace,
    val cameFrom: LeftConversation?,
) : SavedStateRegistryOwner {
    private val controller = SavedStateRegistryController.create(this)

    override val savedStateRegistry get() = controller.savedStateRegistry

    /** Never further than CREATED: only the registry asks, which is restored by then. */
    override val lifecycle = LifecycleRegistry(this)

    /** Whether its state was asked for since its screen last started: leaving the composition now is not for good. */
    var mayComeBack = false

    /** The check whether [cameFrom] still holds. */
    var check: Job? = null

    init {
        controller.performRestore(cameFrom?.state)
        lifecycle.currentState = Lifecycle.State.CREATED
    }

    /** The state as it is now, which tells the view models that they may come back (`SavedInBackground`). */
    fun save(): Bundle = Bundle().also(controller::performSave)
}
