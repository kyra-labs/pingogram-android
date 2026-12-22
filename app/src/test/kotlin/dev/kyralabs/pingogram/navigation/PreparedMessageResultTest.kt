package dev.kyralabs.pingogram.navigation

import android.app.Application
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.createGraph
import dev.kyralabs.pingogram.core.navigation.ChatsRoute
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute
import dev.kyralabs.pingogram.core.navigation.PreparedMessageResult
import dev.kyralabs.pingogram.core.navigation.PreparedMessageRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * How a Mini App's prepared message ended reaches the Mini App: [endPreparedMessage] leaves the sheet and hands the
 * result to the Mini App beneath it, in a real graph with the app's destinations' kinds. The Mini App's screen reads it
 * from the saved state of the back-stack entry it is drawn in, as its view model's own saved state never sees it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PreparedMessageResultTest {
    private val navController =
        NavHostController(RuntimeEnvironment.getApplication()).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
            navigatorProvider.addNavigator(DialogNavigator())
            setLifecycleOwner(ResumedOwner())
            setViewModelStore(ViewModelStore())
            graph =
                createGraph(startDestination = ChatsRoute) {
                    composable<ChatsRoute> {}
                    composable<MiniAppRoute> {}
                    dialog<PreparedMessageRoute> {}
                }
        }

    @Test
    fun `a prepared message's result reaches the saved state the Mini App's screen reads`() {
        val miniApp = openSheetAboveMiniApp()

        navController.endPreparedMessage(PreparedMessageResult.Sent)

        assertEquals(miniApp, navController.currentBackStackEntry)
        val read = miniApp.savedStateHandle.get<Array<String>>(PreparedMessageResult.KEY)
        assertEquals(PreparedMessageResult.Sent, PreparedMessageResult.fromSaved(read))
    }

    @Test
    fun `the saved state a view model of the Mini App's entry is given never sees the result`() {
        val miniApp = openSheetAboveMiniApp()
        val viewModelSavedState = viewModelSavedState(miniApp)

        navController.endPreparedMessage(PreparedMessageResult.Sent)

        assertNull(viewModelSavedState.get<Array<String>>(PreparedMessageResult.KEY))
    }

    /** Opens the Mini App, then its prepared message's sheet above it; the Mini App's entry. */
    private fun openSheetAboveMiniApp(): NavBackStackEntry {
        navController.navigate(MINI_APP)
        val miniApp = navController.getBackStackEntry<MiniAppRoute>()
        navController.navigate(PreparedMessageRoute(BOT, "msg-1"))
        return miniApp
    }

    /** The saved state a view model of [entry] is given: its own, made from the entry as `hiltViewModel()` makes it. */
    private fun viewModelSavedState(entry: NavBackStackEntry): SavedStateHandle =
        ViewModelProvider
            .create(
                entry,
                viewModelFactory { initializer { SavedStateHolder(createSavedStateHandle()) } },
                entry.defaultViewModelCreationExtras,
            )[SavedStateHolder::class]
            .handle

    private class SavedStateHolder(
        val handle: SavedStateHandle,
    ) : ViewModel()

    /** The activity, resumed, so that the back stack's entries are too. */
    private class ResumedOwner : LifecycleOwner {
        override val lifecycle: Lifecycle =
            LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    private companion object {
        const val BOT = 20L
        val MINI_APP = MiniAppRoute(BOT, chatId = 10L, source = "Button", url = "https://example.org/app")
    }
}
