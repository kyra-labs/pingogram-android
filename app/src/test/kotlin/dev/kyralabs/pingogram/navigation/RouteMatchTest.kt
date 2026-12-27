package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.navigation
import dev.kyralabs.pingogram.core.navigation.AuthRoute
import dev.kyralabs.pingogram.core.navigation.ChatRoute
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.ContactsRoute
import dev.kyralabs.pingogram.core.navigation.MainGraph
import dev.kyralabs.pingogram.core.navigation.MakeStickerRoute
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.navigation.NewStoryRoute
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.navigation.ProfilePhotoViewerRoute
import dev.kyralabs.pingogram.core.navigation.QrScannerRoute
import dev.kyralabs.pingogram.core.navigation.SettingsRoute
import dev.kyralabs.pingogram.core.navigation.StoryViewerRoute
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.reflect.KClass

/**
 * [isRoute] answers as navigation's `hasRoute` does, for the routes the shell checks, in a graph made the way the app
 * makes its own: routes with path and query arguments, `object` routes, and the main graph nested in the root.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RouteMatchTest {
    private val graph: NavGraph =
        NavHostController(RuntimeEnvironment.getApplication())
            .apply { navigatorProvider.addNavigator(ComposeNavigator()) }
            .run {
                createGraph(startDestination = MainGraph) {
                    navigation<MainGraph>(startDestination = ChatsRoute) {
                        composable<ChatsRoute> {}
                        composable<ContactsRoute> {}
                        composable<SettingsRoute> {}
                        composable<ChatRoute> {}
                        composable<MediaViewerRoute> {}
                        composable<ProfilePhotoViewerRoute> {}
                        composable<StoryViewerRoute> {}
                        composable<NewStoryRoute> {}
                        composable<MakeStickerRoute> {}
                        composable<PhotoEditorRoute> {}
                        composable<QrScannerRoute> {}
                        composable<MiniAppRoute> {}
                    }
                    composable<AuthRoute> {}
                }
            }

    private val mainGraph: NavGraph = graph.filterIsInstance<NavGraph>().single()

    /** The root, the main graph and every destination in either. */
    private val destinations: List<NavDestination> = listOf(graph, mainGraph) + graph + mainGraph

    @Test
    fun `isRoute answers as hasRoute for every destination and route`() {
        ROUTES.forEach { route ->
            destinations.forEach { destination ->
                assertEquals(
                    "${destination.route} is ${route.simpleName}",
                    destination.hasRoute(route),
                    destination.isRoute(serializer(route.java)),
                )
            }
        }
        assertTrue(mainGraph.any { it.isRoute(MiniAppRoute.serializer()) })
    }

    @Test
    fun `a full screen destination is one, in the main graph, and no tab`() {
        val miniApp = destination<MiniAppRoute>()

        assertTrue(miniApp.isFullScreen())
        assertTrue(miniApp.isInMainGraph())
        assertEquals(null, miniApp.topLevelDestination())
    }

    @Test
    fun `the chats tab is in the main graph, not full screen, and the chats tab`() {
        val chats = destination<ChatsRoute>()

        assertFalse(chats.isFullScreen())
        assertTrue(chats.isInMainGraph())
        assertEquals(TopLevelDestination.Chats, chats.topLevelDestination())
        assertTrue(chats.isInHierarchy(TopLevelDestination.Chats))
        assertFalse(chats.isInHierarchy(TopLevelDestination.Settings))
    }

    @Test
    fun `the login flow is outside the main graph`() {
        val auth = destination<AuthRoute>()

        assertTrue(auth.isAuth())
        assertFalse(auth.isInMainGraph())
        assertFalse(auth.isFullScreen())
    }

    private inline fun <reified T : Any> destination(): NavDestination = destinations.single { it.hasRoute<T>() }

    private companion object {
        val ROUTES: List<KClass<*>> =
            listOf(
                MainGraph::class,
                ChatsRoute::class,
                ContactsRoute::class,
                SettingsRoute::class,
                ChatRoute::class,
                MediaViewerRoute::class,
                ProfilePhotoViewerRoute::class,
                StoryViewerRoute::class,
                NewStoryRoute::class,
                MakeStickerRoute::class,
                PhotoEditorRoute::class,
                QrScannerRoute::class,
                MiniAppRoute::class,
                AuthRoute::class,
            )
    }
}
