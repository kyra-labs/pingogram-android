package dev.kyralabs.pingogram.feature.settings.ui.stickers

import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.StickerSetKind
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.preview.StickerSetSheetPreviewStates
import dev.kyralabs.pingogram.feature.settings.ui.stickers.set.StickerSetContent
import dev.kyralabs.pingogram.feature.settings.ui.stickers.set.StickerSetLinkAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sticker set sheet's "Share" and "Copy link", and the link they hand out. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class StickerSetLinkTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<StickerSetLinkAction>()

    @Test
    fun `share and copy link hand their action out`() {
        show()
        composeRule.onNodeWithText("Share").performClick()
        composeRule.onNodeWithText("Copy link").performClick()
        assertEquals(listOf(StickerSetLinkAction.Share, StickerSetLinkAction.Copy), actions)
    }

    @Test
    @Config(sdk = [SDK_BEFORE_13])
    fun `before Android 13 copy link says the link was copied`() {
        show()
        composeRule.onNodeWithText("Copy link").performClick()
        composeRule.onNodeWithText("Link copied").assertIsDisplayed()
    }

    @Test
    fun `from Android 13 copy link leaves the confirmation to Android`() {
        show()
        composeRule.onNodeWithText("Copy link").performClick()
        composeRule.onNodeWithText("Copy link").assertIsDisplayed()
    }

    @Test
    fun `the link of a set of stickers or of emoji`() {
        assertEquals("https://t.me/addstickers/Bees", stickerSetLink("Bees"))
        assertEquals("https://t.me/addemoji/Bees", stickerSetLink("Bees", StickerSetKind.Emoji))
    }

    @Test
    fun `copying puts the set's link on the clipboard`() {
        val activity = composeRule.activity
        activity.copyStickerSetLink("Bees")
        val clip = activity.getSystemService(ClipboardManager::class.java).primaryClip
        assertEquals("https://t.me/addstickers/Bees", clip?.getItemAt(0)?.text)
    }

    private fun show() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                StickerSetContent(
                    StickerSetSheetPreviewStates.notAdded,
                    onEvent = {},
                    onLink = { actions += it },
                    onClose = {},
                )
            }
        }
    }

    private companion object {
        /** Android 12L, the last before the system confirms a copy itself. */
        const val SDK_BEFORE_13 = 32
    }
}
