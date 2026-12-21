package dev.kyralabs.pingogram.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import dev.kyralabs.pingogram.core.navigation.SearchRoute
import dev.kyralabs.pingogram.feature.chats.navigation.GlobalSearchState

/**
 * Whether search shows: docked in the Chats tab's list pane ([GlobalSearchState.isDocked]), or anywhere on the back
 * stack, also below a conversation it opened. The search button is away meanwhile, so it never opens a second search
 * and only search's own coming and going moves it ([SearchButtonSlot]). Derived, so that only opening or leaving search
 * recomposes the shell.
 *
 * The back stack is asked for search's entry only while one may be on it ([LastRouteEntry]).
 */
@Composable
internal fun rememberSearchOpen(
    navController: NavController,
    search: GlobalSearchState,
): State<Boolean> {
    val currentEntry = navController.currentBackStackEntryAsState()
    val lastSearch = remember(navController) { lastRouteEntry(SearchRoute.serializer()) }
    return remember(navController, currentEntry, search, lastSearch) {
        derivedStateOf {
            // Read for every change of the destination, which is when the back stack changes.
            lastSearch.saw(currentEntry.value)
            search.isDocked ||
                (lastSearch.mayBeOnStack() && runCatching { navController.getBackStackEntry<SearchRoute>() }.isSuccess)
        }
    }
}
