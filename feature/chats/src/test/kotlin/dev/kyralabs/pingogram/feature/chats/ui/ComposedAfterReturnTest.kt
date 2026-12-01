package dev.kyralabs.pingogram.feature.chats.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [ComposedAfterReturn] never waits but on the chat list's return ([ProvideListReturn]): not on its first appearance,
 * and not when its saved height comes back without a return, as when a row scrolls back into view or after process
 * death. The return itself is tested with the list (`ChatListRecompositionTest`).
 */
@RunWith(RobolectricTestRunner::class)
class ComposedAfterReturnTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var compositions = 0

    @Test
    fun `on the list's first appearance, and when its height comes back without a return, it composes at once`() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            ProvideListReturn(remember { ListReturn() }) {
                ComposedAfterReturn {
                    compositions++
                    BasicText(TEXT)
                }
            }
        }
        composeRule.onNodeWithText(TEXT).assertExists()
        val firstAppearance = compositions

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(1, firstAppearance)
        assertEquals(2, compositions)
        composeRule.onNodeWithText(TEXT).assertExists()
    }

    private companion object {
        const val TEXT = "rings"
    }
}
