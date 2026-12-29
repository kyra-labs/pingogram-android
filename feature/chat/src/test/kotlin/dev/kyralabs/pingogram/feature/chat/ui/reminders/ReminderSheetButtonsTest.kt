package dev.kyralabs.pingogram.feature.chat.ui.reminders

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.kyralabs.pingogram.core.testing.withTexts
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where the reminder sheet's two buttons stand: at the sheet's two sides while their texts fit there, whatever the font
 * size, else "Set reminder" above, both as wide as the sheet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ReminderSheetButtonsTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `long texts stack at the normal font size`() {
        setSheet(delete = "Delete this reminder for good", set = "Remind me about this message")

        val set = bounds("Remind me about this message")
        val delete = bounds("Delete this reminder for good")
        assertTrue("Set $set is above Delete $delete", set.bottom < delete.top)
        listOf(set, delete).forEach {
            assertEquals("as wide as the sheet's content", note().left to note().right, it.left to it.right)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `short texts stand side by side at 200 percent font`() {
        setSheet(delete = "Delete", set = "Set")

        val set = bounds("Set")
        val delete = bounds("Delete")
        assertEquals("at the same height", delete.top, set.top, 0f)
        assertEquals("at the two sides", note().left to note().right, delete.left to set.right)
    }

    private fun setSheet(
        delete: String,
        set: String,
    ) = composeRule.setContent {
        val texts = mapOf(R.string.reminder_delete to delete, R.string.reminder_set to set)
        CompositionLocalProvider(LocalResources provides composeRule.activity.resources.withTexts(texts)) {
            PingogramTheme(dynamicColor = false) {
                Surface { ReminderSheetContent(ReminderSheetPreviewData.existing, onEvent = {}) }
            }
        }
    }

    private fun note(): Rect = bounds("Pack ID and charger")

    private fun bounds(text: String): Rect = composeRule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
}
