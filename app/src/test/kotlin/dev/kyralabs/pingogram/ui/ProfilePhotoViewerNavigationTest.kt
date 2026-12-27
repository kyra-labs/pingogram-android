package dev.kyralabs.pingogram.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.MainActivityUiState
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.navigation.ProfilePhotoViewerRoute
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.trace.MediaViewerTrace
import dev.kyralabs.pingogram.ui.ChatsScript.ADA
import dev.kyralabs.pingogram.ui.ChatsScript.ADA_TITLE
import org.drinkless.tdlib.TdApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * The viewer of a user's profile photos in the app: full screen, on the photo of its route among the user's others,
 * with the real view model and repositories on a [FakeTdlibClient].
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ProfilePhotoViewerNavigationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val activityRegistration = ActivityRegistration(HiltTestActivity::class.java)

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<HiltTestActivity>()

    @BindValue
    @JvmField
    val tdlibClient: TdlibClient =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { tdlib ->
            ChatsScript.install(tdlib)
            val photos = arrayOf(profilePhoto(id = 9), profilePhoto(id = 8))
            tdlib.on(TdApi.GetUserProfilePhotos::class, TdResult.Success(TdApi.ChatPhotos(photos.size, photos)))
        }

    private lateinit var navController: NavHostController

    @Test
    fun `a user's photo opens full screen at its place, and Back returns to the page below`() {
        val below = openPhoto()

        assertTrue(navController.currentDestination?.hasRoute<ProfilePhotoViewerRoute>() == true)
        val chats = RuntimeEnvironment.getApplication().getString(R.string.nav_chats)
        composeRule.onAllNodes(isSelectable() and hasText(chats)).assertCountEquals(0)

        goBack()

        assertEquals(below, navController.currentDestination)
        composeRule.onAllNodes(hasContentDescription("Photo, ", substring = true)).assertCountEquals(0)
    }

    /** `OpenMediaBenchmark` reads the section: one left open would count until the next viewer closes. */
    @Test
    fun `closing a user's photo ends the close section that it began`() {
        openPhoto()
        ShadowTrace.reset()

        goBack()

        val section = MediaViewerTrace.CLOSE_SECTION
        assertEquals(1, ShadowTrace.getPreviousAsyncSections().count { it.sectionName == section })
        assertEquals(0, ShadowTrace.getCurrentAsyncSections().count { it.sectionName == section })
    }

    /** Opens the second of Ada's two photos above the chat list; the destination below it. */
    private fun openPhoto(): NavDestination? {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                PingogramApp(
                    uiState = MainActivityUiState.SignedIn,
                    navController = rememberNavController().also { navController = it },
                )
            }
        }
        await(hasContentDescription(ADA_TITLE, substring = true))
        val below = navController.currentDestination
        composeRule.runOnUiThread { navController.navigate(ProfilePhotoViewerRoute(ADA, photoId = 8)) }
        await(hasContentDescription("Photo, 2 of 2, Ada Lovelace", substring = true))
        return below
    }

    private fun goBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun await(matcher: SemanticsMatcher) =
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    private fun profilePhoto(id: Long): TdApi.ChatPhoto {
        val size = TdApi.PhotoSize("x", TdApiFixtures.file(id.toInt() + 900), 640, 640, intArrayOf())
        return TdApi.ChatPhoto(id, 1_700_000_000, null, arrayOf(size), null, null, null)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
