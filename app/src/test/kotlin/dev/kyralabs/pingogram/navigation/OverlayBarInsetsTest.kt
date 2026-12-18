package dev.kyralabs.pingogram.navigation

import android.app.Application
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.kyralabs.pingogram.core.ui.navigation.OverlayHost
import dev.kyralabs.pingogram.core.ui.navigation.overlay
import dev.kyralabs.pingogram.core.ui.navigation.rememberOverlayNavigator
import dev.kyralabs.pingogram.ui.ActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.view.WindowInsets as WindowInsetsOfView
import dev.kyralabs.pingogram.core.navigation.ChatsRoute as Conversation
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute as Picture

/**
 * The system bars' insets under `core:ui`'s overlays: while an overlay hides the bars, as the media viewer does with
 * its chrome, the conversation below keeps its composer where it was, also after the overlay closed and until the bars
 * are back; with no overlay, the screen follows the bars as before, and nothing below recomposes for the hold.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OverlayBarInsetsTest {
    @get:Rule(order = 0)
    val activityRegistration = ActivityRegistration(ComponentActivity::class.java)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController

    /** Where the composer's bottom edge is, in pixels from the top. */
    private var composerBottom = 0f

    /** How often the reader of the navigation bar's inset composed. */
    private var insetReads = 0

    private fun setContent() {
        composeRule.setContent {
            val controller = rememberNavController().also { navController = it }
            OverlayHost(rememberOverlayNavigator(controller)) {
                NavHost(controller, startDestination = Conversation) {
                    composable<Conversation> { ConversationScreen() }
                    overlay<Picture> { Box(Modifier.fillMaxSize()) { Text(PICTURE) } }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Composable
    private fun ConversationScreen() {
        Box(Modifier.fillMaxSize()) {
            NavigationBarReader()
            Text(
                COMPOSER,
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .onGloballyPositioned { composerBottom = it.boundsInRoot().bottom },
            )
        }
    }

    @Composable
    private fun NavigationBarReader() {
        insetReads++
        WindowInsets.navigationBars.getBottom(LocalDensity.current)
    }

    @Test
    fun `while an overlay hides the bars, the composer below stays, also as it closes, until the bars are back`() {
        setContent()
        dispatch(insets(barsShown = true))
        val shown = composerBottom

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        dispatch(insets(barsShown = false))
        assertEquals("bars hidden under the overlay", shown, composerBottom)

        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.waitForIdle()
        dispatch(insets(barsShown = false))
        assertEquals("overlay gone, bars still hidden", shown, composerBottom)

        dispatch(insets(barsShown = true))
        assertEquals("bars back", shown, composerBottom)
        // The hold let go: the screen follows the bars again.
        dispatch(insets(barsShown = false))
        assertEquals(shown + NAVIGATION_BAR, composerBottom)
    }

    @Test
    fun `with no overlay the screen follows the bars, and an overlay over shown bars recomposes nothing`() {
        setContent()
        dispatch(insets(barsShown = true))
        val shown = composerBottom
        val reads = insetReads

        composeRule.runOnUiThread { navController.navigate(Picture(chatId = 1, messageId = 7)) }
        composeRule.waitForIdle()
        dispatch(insets(barsShown = true))
        composeRule.runOnUiThread { navController.popBackStack() }
        composeRule.waitForIdle()
        dispatch(insets(barsShown = true))
        assertEquals(reads, insetReads)

        dispatch(insets(barsShown = false))
        assertEquals(shown + NAVIGATION_BAR, composerBottom)
    }

    /** Hands [insets] to the activity's Compose view, as the window does. */
    private fun dispatch(insets: WindowInsetsOfView) {
        composeRule.runOnUiThread {
            composeRule.activity
                .findViewById<ViewGroup>(android.R.id.content)
                .getChildAt(0)
                .dispatchApplyWindowInsets(insets)
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val COMPOSER = "Message"
        const val PICTURE = "Picture"
        const val NAVIGATION_BAR = 48
        val STATUS_BAR_INSETS = Insets.of(0, 63, 0, 0)
        val NAVIGATION_BAR_INSETS = Insets.of(0, 0, 0, NAVIGATION_BAR)

        /** A phone's insets with the bars [barsShown] or hidden. */
        fun insets(barsShown: Boolean): WindowInsetsOfView =
            checkNotNull(
                WindowInsetsCompat
                    .Builder()
                    .setInsets(Type.statusBars(), if (barsShown) STATUS_BAR_INSETS else Insets.NONE)
                    .setInsetsIgnoringVisibility(Type.statusBars(), STATUS_BAR_INSETS)
                    .setVisible(Type.statusBars(), barsShown)
                    .setInsets(Type.navigationBars(), if (barsShown) NAVIGATION_BAR_INSETS else Insets.NONE)
                    .setInsetsIgnoringVisibility(Type.navigationBars(), NAVIGATION_BAR_INSETS)
                    .setVisible(Type.navigationBars(), barsShown)
                    .build()
                    .toWindowInsets(),
            )
    }
}
