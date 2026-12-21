package dev.kyralabs.pingogram.ui

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import dev.kyralabs.pingogram.navigation.isRoute
import kotlinx.serialization.KSerializer

/**
 * The last entry of one route seen as the current destination: that route can be on the back stack only until the entry
 * is destroyed, which Navigation does once it is popped and its way out has ended. Lets the shell ask the back stack
 * for the route only while it may hold it: [NavController.getBackStackEntry] throws where it does not, which, asked at
 * every change of the destination, was most navigations. Main thread only.
 */
internal class LastRouteEntry(
    private val isRoute: (NavDestination) -> Boolean,
) {
    private var entry: NavBackStackEntry? = null

    /** [current] is the destination now: kept if it is the route. */
    fun saw(current: NavBackStackEntry?) {
        if (current != null && isRoute(current.destination)) entry = current
    }

    /** False once no entry of the route is left that the back stack may still hold. */
    fun mayBeOnStack(): Boolean {
        val last = entry ?: return false
        if (last.lifecycle.currentState == Lifecycle.State.DESTROYED) entry = null
        return entry != null
    }
}

/** A [LastRouteEntry] for the route of [serializer], e.g. `SearchRoute.serializer()`. */
internal fun lastRouteEntry(serializer: KSerializer<*>): LastRouteEntry = LastRouteEntry { it.isRoute(serializer) }
