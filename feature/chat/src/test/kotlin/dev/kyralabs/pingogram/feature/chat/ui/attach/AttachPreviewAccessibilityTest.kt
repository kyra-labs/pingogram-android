package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.content.PreviewImages
import dev.kyralabs.pingogram.feature.chat.ui.preview.AttachPreviewData
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The attach preview for screen readers and touch (audit A15): every photo's and video's remove button, drawn small
 * at the thumbnail's corner, is named and takes a 48 dp touch target, as every other control of the sheet does, and so
 * does a photo's edit button beside it; an edited photo is heard as edited, a GIF as one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class AttachPreviewAccessibilityTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `every control of the media preview has a name and a touch target`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages {
                        AttachPreviewSheet(
                            preview = AttachPreviewData.media,
                            caption = ComposerText(),
                            onEvent = {},
                            onSend = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Remove Photo 1 of 4", substring = true).assertExists()
        composeRule.assertAccessible()
    }

    @Test
    fun `a photo's edit button is named and takes a touch target, and an edited photo is heard as edited`() {
        val edits = mutableListOf<ChatEvent>()
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages {
                        AttachPreviewSheet(
                            preview = AttachPreviewData.edited,
                            caption = ComposerText(),
                            onEvent = { edits += it },
                            onSend = {},
                            canEdit = true,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Photo 1 of 3, edited").assertExists()
        composeRule.onNodeWithContentDescription("Remove Photo 1 of 3").assertExists()
        // Not while its edit is applied.
        composeRule.onNodeWithContentDescription("Edit Photo 2 of 3").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Edit Photo 3 of 3").performClick()
        composeRule.assertAccessible()
        assertEquals(listOf<ChatEvent>(ChatEvent.EditPhoto(2)), edits)
    }

    @Test
    fun `a photo whose edit failed is heard so, its tap edits it again, and the sheet says why sending waits`() {
        val events = mutableListOf<ChatEvent>()
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages {
                        AttachPreviewSheet(
                            preview = AttachPreviewData.editFailed,
                            caption = ComposerText(),
                            onEvent = { events += it },
                            onSend = {},
                            canEdit = true,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Couldn't apply your edits.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Send").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Photo 1 of 3, edited").assertHasNoClickAction()
        composeRule.onNodeWithContentDescription("Photo 2 of 3, edits not applied").performClick()
        composeRule.assertAccessible()
        assertEquals(listOf<ChatEvent>(ChatEvent.EditPhoto(1)), events)
    }

    @Test
    fun `the edit button goes while its edit is applied, the remove button staying where it is`() {
        val plain = AttachPreviewData.edited.items[2] as PreviewItem.Ready
        var item by mutableStateOf(plain)
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages { MediaPreviewItem(item, position = 1, count = 1, onRemove = {}, onEdit = {}) }
                }
            }
        }
        val remove = composeRule.onNodeWithContentDescription("Remove Photo 1 of 1")
        val before = remove.getUnclippedBoundsInRoot()

        item = plain.copy(isApplying = true)
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Edit Photo 1 of 1").assertDoesNotExist()
        assertEquals(before, remove.getUnclippedBoundsInRoot())

        item = plain
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Edit Photo 1 of 1").assertExists()
        assertEquals(before, remove.getUnclippedBoundsInRoot())
    }

    @Test
    fun `a GIF among the media is named as a GIF, not by its file name`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                PingogramTheme(dynamicColor = false) {
                    PreviewImages {
                        AttachPreviewSheet(
                            preview = AttachPreviewData.gif,
                            caption = ComposerText(),
                            onEvent = {},
                            onSend = {},
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("GIF 2 of 2").assertExists()
        composeRule.onNodeWithContentDescription("Remove GIF 2 of 2").assertExists()
        composeRule.onNodeWithContentDescription("File dancing.gif", substring = true).assertDoesNotExist()
        composeRule.assertAccessible()
    }
}
