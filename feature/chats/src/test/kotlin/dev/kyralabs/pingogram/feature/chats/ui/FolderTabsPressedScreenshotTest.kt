package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.domain.repository.FolderTabStyle
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A folder tab under a finger, in each of the three tab styles: it is wider, its neighbours' padding is narrower, and
 * their names and three-digit badges are whole (`docs/DESIGN_SYSTEM.md` §6 "Folder tabs"). In a window wide enough for
 * the bars, whose edges fade where they scroll.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w500dp-h891dp-xxhdpi")
class FolderTabsPressedScreenshotTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun pressedLight() = capture(ScreenshotVariant.Light, "pressedLight")

    @Test
    fun pressedDark() = capture(ScreenshotVariant.Dark, "pressedDark")

    private fun capture(
        variant: ScreenshotVariant,
        name: String,
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                Surface(Modifier.testTag(BARS)) {
                    Column(
                        Modifier.padding(MaterialTheme.spacing.small),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                    ) {
                        FolderTabStyle.entries.forEach { style ->
                            CompositionLocalProvider(LocalChatSwipes provides ChatSwipes(folderTabStyle = style)) {
                                FolderTabs(tabs = TABS, selectedFolderId = null, onSelect = {})
                            }
                        }
                    }
                }
            }
        }
        val pressed = composeRule.onAllNodes(hasContentDescription(PRESSED)).fetchSemanticsNodes()

        composeRule.onRoot().performTouchInput {
            pressed.forEachIndexed { pointer, tab -> down(pointer, tab.boundsInRoot.center) }
        }
        // Past the press's delay in a scrolling row and its spring, short of a long press.
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeBy(PRESSED_MILLIS)

        composeRule.onNodeWithTag(BARS).captureRoboImage(goldenPath(javaClass, name))
    }

    private companion object {
        const val BARS = "bars"
        const val PRESSED = "Work"
        const val PRESSED_MILLIS = 380L
        val TABS =
            persistentListOf(
                FolderTab.AllChats(unreadCount = 34),
                FolderTab.Folder(id = 1, title = PRESSED, unreadCount = 0),
                FolderTab.Folder(id = 2, title = "Pets", unreadCount = 286),
            )
    }
}
