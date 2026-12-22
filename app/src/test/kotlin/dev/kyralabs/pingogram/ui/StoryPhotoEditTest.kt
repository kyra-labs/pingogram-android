package dev.kyralabs.pingogram.ui

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.core.navigation.NewStoryRoute
import dev.kyralabs.pingogram.core.navigation.PhotoEditorRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeActivityResultRegistry
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import dev.kyralabs.pingogram.feature.media.R as MediaR

/**
 * Editing a picked photo of a new story through the app's own graph (`docs/adr/0054-photo-editor.md` §3): "Edit photo"
 * opens the photo editor, which leaves the edit in the saved state of the story's back-stack entry, where the story
 * reads it and shows the photo edited. The view models and repositories are the real ones, on a [FakeTdlibClient]; the
 * gallery is a [GalleryProvider].
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoryPhotoEditTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready)
            .also(ChatsScript::install)

    private val gallery = FakeActivityResultRegistry()
    private lateinit var navController: NavHostController

    @Test
    fun `the edit reaches the photo of the new story`() {
        Robolectric.setupContentProvider(GalleryProvider::class.java, GalleryProvider.AUTHORITY)
        setApp()
        composeRule.runOnUiThread { navController.navigate(NewStoryRoute) }
        // Android's photo picker opens by itself, and hands over one photo.
        composeRule.waitUntil(TIMEOUT_MILLIS) { gallery.launches.isNotEmpty() }
        composeRule.runOnUiThread { gallery.answer(gallery.launches.single(), listOf<Uri>(GalleryProvider.PHOTO)) }

        click(hasContentDescription(string(MediaR.string.new_story_edit)))
        click(hasContentDescription(string(MediaR.string.photo_editor_rotate)))
        assertTrue(navController.currentDestination!!.hasRoute<PhotoEditorRoute>())
        click(hasText(string(MediaR.string.photo_editor_done)) and isEnabled())

        val photo = string(MediaR.string.new_story_a11y_photo, 1, 1)
        await(hasContentDescription(string(MediaR.string.new_story_a11y_edited, photo)))
        assertTrue(navController.currentDestination!!.hasRoute<NewStoryRoute>())
    }

    private fun setApp() =
        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides gallery.owner) {
                PingogramTheme(dynamicColor = false) {
                    PingogramApp(
                        uiState = MainActivityUiState.SignedIn,
                        navController = rememberNavController().also { navController = it },
                    )
                }
            }
        }

    private fun click(matcher: SemanticsMatcher) {
        await(matcher)
        composeRule.onNode(matcher).performClick()
    }

    /** Waits for [matcher]: the screens get their state, and the photo its picture, from background dispatchers. */
    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil("${matcher.description} shows", TIMEOUT_MILLIS) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }

    private fun string(
        @StringRes id: Int,
        vararg arguments: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *arguments)

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
