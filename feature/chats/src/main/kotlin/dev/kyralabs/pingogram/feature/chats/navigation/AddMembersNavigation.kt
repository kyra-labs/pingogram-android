package dev.kyralabs.pingogram.feature.chats.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.kyralabs.pingogram.core.navigation.AddMembersRoute
import dev.kyralabs.pingogram.core.ui.wallpaper.ChatColorsTheme
import dev.kyralabs.pingogram.feature.chats.ui.create.AddMembersScreen

/**
 * Adds adding people to a group or channel (`REQUIREMENTS.md` FR-P3), [AddMembersRoute], to the graph, in the colors
 * of that chat ([ChatColorsTheme]): [onBack] leaves it without adding, [onDone] once the people were added, so the page
 * below reads its members again.
 */
fun NavGraphBuilder.addMembersScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    composable<AddMembersRoute> { entry ->
        val route = entry.toRoute<AddMembersRoute>()
        ChatColorsTheme(route.chatId) {
            AddMembersScreen(isChannel = route.isChannel, onBack = onBack, onDone = onDone)
        }
    }
}
