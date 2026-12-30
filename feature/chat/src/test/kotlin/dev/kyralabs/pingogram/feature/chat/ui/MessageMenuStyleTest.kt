package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.testing.FakeMessageMenuSettingsRepository
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where a tapped message's actions open: as Settings → Chats → "Message menu" says (`REQUIREMENTS.md` FR-C6). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-mdpi")
class MessageMenuStyleTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val robot by lazy { TallMessageRobot(composeRule) }
    private var style by mutableStateOf(MessageMenuStyle.FromBottom)
    private val lifts = mutableListOf<MessageLiftState>()

    private fun setScreen() =
        robot.setScreen(
            TallMessages.shortPost,
            lift = { rememberMessageLiftState().also { lifts += it } },
        ) { screen -> CompositionLocalProvider(LocalMessageMenuStyle provides style) { screen() } }

    private fun tapMessage() {
        val text = composeRule.onNodeWithText(TallMessages.START, substring = true, useUnmergedTree = true)
        val place = text.fetchSemanticsNode().boundsInWindow.center
        composeRule.onRoot().performTouchInput { click(place) }
        composeRule.waitForIdle()
    }

    @Test
    fun `from the bottom, a tapped message's actions open in their sheet and nothing is lifted`() {
        setScreen()

        tapMessage()

        composeRule.onNode(isDialog()).assertExists()
        assertNull(robot.copy())
    }

    @Test
    fun `a choice changed meanwhile counts from the next tap on, in the same chat`() {
        setScreen()
        tapMessage()
        robot.update { it.copy(messageActions = null) }

        style = MessageMenuStyle.NextToMessage
        composeRule.waitForIdle()
        tapMessage()

        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertNotNull(robot.copy())
        lifts.forEach { assertSame("What is selected stays", lifts.first(), it) }
    }

    @Test
    fun `the chat follows the setting, next to the message until it is read`() =
        withSettings(FakeMessageMenuSettingsRepository(MessageMenuStyle.FromBottom)) { settings, viewModel ->
            assertEquals(MessageMenuStyle.NextToMessage, viewModel.style.value)

            backgroundScope.launch { viewModel.style.collect {} }
            runCurrent()
            assertEquals(MessageMenuStyle.FromBottom, viewModel.style.value)

            settings.setStyle(MessageMenuStyle.NextToMessage)
            runCurrent()
            assertEquals(MessageMenuStyle.NextToMessage, viewModel.style.value)
        }

    @Test
    fun `the chat follows what is switched off, nothing until it is read`() =
        withSettings(
            FakeMessageMenuSettingsRepository(switchedOff = persistentSetOf(MessageMenuItem.Copy)),
        ) { settings, viewModel ->
            assertEquals(emptySet<MessageMenuItem>(), viewModel.switchedOff.value)

            backgroundScope.launch { viewModel.switchedOff.collect {} }
            runCurrent()
            assertEquals(setOf(MessageMenuItem.Copy), viewModel.switchedOff.value)

            settings.setShown(MessageMenuItem.Copy, shown = true)
            runCurrent()
            assertEquals(emptySet<MessageMenuItem>(), viewModel.switchedOff.value)
        }

    private fun withSettings(
        settings: FakeMessageMenuSettingsRepository,
        test: suspend TestScope.(FakeMessageMenuSettingsRepository, MessageMenuViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            test(settings, MessageMenuViewModel(settings))
        } finally {
            Dispatchers.resetMain()
        }
    }
}
