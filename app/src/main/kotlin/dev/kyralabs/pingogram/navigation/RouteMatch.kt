package dev.kyralabs.pingogram.navigation

import androidx.navigation.NavDestination
import kotlinx.serialization.KSerializer

/**
 * Whether this destination is the route [serializer] describes: what navigation's `hasRoute` answers, without its
 * lookup. `hasRoute(KClass)` and `hasRoute<T>()` find the route's serializer by reflection at every call, as
 * kotlinx.serialization's `serializer(KClass)` keeps no cache, and for a route that is an `object` that lookup throws
 * and catches an exception, whose stack trace costs more the deeper the call. A type-safe destination's route is its
 * pattern: the route's serial name, then `/{name}` for each path argument and `?name={name}` and `&name={name}` for
 * the others. Pass the serializer by name, `ChatRoute.serializer()`, which calls the one the compiler plugin made:
 * `serializer<T>()` in an inline function looks the route up too, once per type.
 */
internal fun NavDestination.isRoute(serializer: KSerializer<*>): Boolean {
    val pattern = route ?: return false
    val name = serializer.descriptor.serialName
    return pattern.startsWith(name) && pattern.getOrNull(name.length).let { it == null || it == '/' || it == '?' }
}
