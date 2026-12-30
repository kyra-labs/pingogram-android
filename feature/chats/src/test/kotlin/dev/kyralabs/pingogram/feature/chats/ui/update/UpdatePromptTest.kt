package dev.kyralabs.pingogram.feature.chats.ui.update

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.AppUpdateStatus
import dev.kyralabs.pingogram.core.testing.FakeAppUpdateRepository
import dev.kyralabs.pingogram.core.testing.sampleAppUpdate
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chats.ui.COMPACT
import dev.kyralabs.pingogram.feature.chats.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card that tells of a newer Pingogram: it waits for the others, opens the Update page, and lets a check run. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class UpdatePromptTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val updates = FakeAppUpdateRepository(AppUpdateStatus(update = sampleAppUpdate, showsCard = true))
    private var isHeldBack by mutableStateOf(false)
    private var opened = 0

    @Test
    fun `it opens the Update page, and a check may be due as it shows`() {
        setPrompt()

        composeRule.onNodeWithText(TITLE).assertIsDisplayed()
        assertEquals(1, updates.dailyChecks)
        composeRule.onNodeWithText("See what's new").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun `it waits while another card shows, but a check may still be due`() {
        isHeldBack = true
        setPrompt()
        composeRule.onNodeWithText(TITLE).assertDoesNotExist()
        assertEquals(1, updates.dailyChecks)

        isHeldBack = false

        composeRule.onNodeWithText(TITLE).assertIsDisplayed()
    }

    @Test
    fun `'Not now' hides it`() {
        setPrompt()

        composeRule.onNodeWithText("Not now").performClick()

        composeRule.onNodeWithText(TITLE).assertDoesNotExist()
        assertEquals(0, opened)
    }

    private fun setPrompt() {
        val viewModel = UpdatePromptViewModel(updates)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                UpdatePromptHost(onOpenUpdate = { opened++ }, isHeldBack = isHeldBack, viewModel = viewModel)
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val TITLE = "Pingogram 2.10.0 is out"
    }
}
