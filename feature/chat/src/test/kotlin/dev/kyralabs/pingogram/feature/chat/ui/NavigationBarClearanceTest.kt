package dev.kyralabs.pingogram.feature.chat.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Without a composer (a channel the user only reads, a group or topic they cannot write in) the newest message still
 * ends above the navigation bar, as it ends above the composer when there is one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class NavigationBarClearanceTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `a chat without a composer keeps its newest message clear of the navigation bar`() {
        show { ChatScreen(state = ChatPreviewData.privateChat.copy(composer = ComposerUiState.Hidden), {}, {}) }

        val newest = composeRule.onNodeWithContentDescription(NEWEST).getBoundsInRoot().bottom

        assertTrue("$newest > ${navigationBarTop()}", newest <= navigationBarTop())
    }

    @Test
    fun `a chat with a composer keeps its newest message above the navigation bar, as before`() {
        show { ChatScreen(state = ChatPreviewData.privateChat, {}, {}) }

        val newest = composeRule.onNodeWithContentDescription(NEWEST).getBoundsInRoot().bottom

        assertTrue("$newest > ${navigationBarTop()}", newest <= navigationBarTop())
    }

    /** [content] in a window whose navigation bar takes [NAVIGATION_BAR] pixels at the bottom. */
    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent { PingogramTheme(dynamicColor = false) { content() } }
        composeRule.runOnUiThread {
            val view = composeRule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAVIGATION_BAR))
                    .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                    .build()
            ViewCompat.dispatchApplyWindowInsets(view, insets)
        }
        composeRule.waitForIdle()
    }

    private fun navigationBarTop(): Dp =
        composeRule.onRoot().getBoundsInRoot().bottom - with(composeRule.density) { NAVIGATION_BAR.toDp() }

    private companion object {
        /** The newest message of [ChatPreviewData.privateChat], as screen readers hear it. */
        const val NEWEST = "Ada, 9:46 AM: See you there!"

        /** A gesture navigation bar's height in pixels. */
        const val NAVIGATION_BAR = 144
    }
}
