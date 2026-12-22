package dev.kyralabs.pingogram.feature.media.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.kyralabs.pingogram.core.navigation.NewStoryRoute
import dev.kyralabs.pingogram.core.ui.photoedit.LocalPhotoEditResults
import dev.kyralabs.pingogram.feature.media.storypost.NewStoryRoute as NewStory

/**
 * Adds posting a story, [NewStoryRoute], to the graph, with the `NavHost`'s transitions for full-screen destinations
 * (`docs/adr/0036-posting-stories.md`): picking the photos and videos, then composing the story. The photo editor,
 * opened above it, leaves its result in the destination's entry (`docs/adr/0054-photo-editor.md` §3). [onClose] leaves
 * it, also once the stories are posted.
 */
fun NavGraphBuilder.newStoryScreen(onClose: () -> Unit) {
    composable<NewStoryRoute> { entry ->
        CompositionLocalProvider(LocalPhotoEditResults provides entry.savedStateHandle) { NewStory(onClose = onClose) }
    }
}

/** Opens posting a story; once, however often it is asked for. */
fun NavController.navigateToNewStory() {
    navigate(NewStoryRoute) { launchSingleTop = true }
}
