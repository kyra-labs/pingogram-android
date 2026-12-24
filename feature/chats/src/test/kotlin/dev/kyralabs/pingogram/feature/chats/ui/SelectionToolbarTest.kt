package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.ui.preview.ChatListPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Add to folder" in the selection toolbar (`docs/DESIGN_SYSTEM.md` §6): where the user has folders, and with room. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionToolbarTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var opened = 0

    @Test
    fun `the toolbar's button opens the folders`() {
        showSelection()

        button(R.string.chat_list_action_add_to_folder).performClick()

        assertEquals(1, opened)
    }

    @Test
    fun `without folders the toolbar has no such button`() {
        showSelection(onAddToFolder = null)

        button(R.string.chat_list_action_add_to_folder).assertDoesNotExist()
        button(R.string.chat_list_action_delete).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = NARROW, fontScale = FONT_SCALE_200)
    fun `all six buttons keep their size on a narrow phone with large text`() {
        showSelection()

        val buttons =
            listOf(
                R.string.chat_list_action_pin,
                R.string.chat_list_action_mute,
                R.string.chat_list_action_mark_read,
                R.string.chat_list_action_archive,
                R.string.chat_list_action_add_to_folder,
                R.string.chat_list_action_delete,
            ).map { button(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        // Side by side at a touch target's distance, so none is squeezed, and all of them on the screen.
        buttons.zipWithNext { one, next -> assertEquals(48f, (next.left - one.left).value, 0.5f) }
        buttons.forEach { assertEquals(buttons.first().width.value, it.width.value, 0.5f) }
        assertTrue("$buttons", buttons.first().left > 0.dp && buttons.last().right < 360.dp)
        composeRule.assertAccessible()
    }

    @Test
    @Config(qualifiers = NARROW)
    fun toolbar() = captureToolbar("toolbar.light", ScreenshotVariant.Light)

    @Test
    @Config(qualifiers = NARROW, fontScale = FONT_SCALE_200)
    fun toolbarFontScale200() = captureToolbar("toolbar.fontScale200", ScreenshotVariant.Dark)

    private fun button(label: Int) = composeRule.onNodeWithContentDescription(composeRule.activity.getString(label))

    private fun captureToolbar(
        name: String,
        variant: ScreenshotVariant,
    ) {
        showSelection(variant)
        composeRule.onRoot().captureRoboImage(goldenPath(javaClass, name))
    }

    private fun showSelection(
        variant: ScreenshotVariant = ScreenshotVariant.Light,
        onAddToFolder: (() -> Unit)? = { opened++ },
    ) {
        composeRule.setContent {
            ScreenshotTheme(variant) {
                ChatListScreen(ChatListPreviewData.selecting, onEvent = {}, onAddToFolder = onAddToFolder)
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        /** A narrow phone (`docs/TESTING.md`). */
        const val NARROW = "w360dp-h740dp-xxhdpi"
    }
}
