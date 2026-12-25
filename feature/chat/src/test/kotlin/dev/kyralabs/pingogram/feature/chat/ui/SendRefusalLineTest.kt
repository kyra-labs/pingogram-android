package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.height
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.component.RefusalLine
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.durationUiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardSheet
import dev.kyralabs.pingogram.feature.chat.ui.preview.ForwardPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.SharePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareBottomSheet
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareEvent
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The line that says why Send sent nothing, read out politely, and what the two sheets send as Send is tapped and once
 * they are cleared to close.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class SendRefusalLineTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val waiting =
        UiText.resource(R.string.forward_slow_mode_wait, UiText.Plain("Compose Café"), durationUiText(45))
    private val waitingText = "Compose Café is in slow mode. You can send there again in 45 seconds."

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun setLine(refusal: UiText?) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { RefusalLine(refusal) }
        }
    }

    @Test
    fun `it shows why, with the chat and the time left`() {
        setLine(waiting)

        composeRule.onNodeWithText(waitingText).assertIsDisplayed()
    }

    @Test
    fun `screen readers announce it politely`() {
        setLine(waiting)

        composeRule
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and
                    (hasText(waitingText) or hasAnyDescendant(hasText(waitingText))),
                useUnmergedTree = true,
            ).assert(hasAnyDescendant(hasText(waitingText)))
    }

    @Test
    fun `a number that changes is announced once, in words that stay, until the line is gone`() {
        val tooMany = mutableIntStateOf(1)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                val count = tooMany.intValue
                RefusalLine(
                    refusal = UiText.Plain("$count too many").takeIf { count > 0 },
                    announcement = UiText.Plain("Too long").takeIf { count > 0 },
                )
            }
        }
        val live =
            composeRule.onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion),
                useUnmergedTree = true,
            )
        val announced =
            live
                .assertCountEquals(1)
                .fetchSemanticsNodes()
                .single()
                .id

        for (count in listOf(2, 24, 1)) {
            tooMany.intValue = count
            composeRule.waitForIdle()
            composeRule.onNodeWithText("$count too many").assertIsDisplayed()
            live.assertCountEquals(1)[0].assert(hasContentDescriptionExactly("Too long"))
            assertEquals(announced, live.fetchSemanticsNodes().single().id)
        }

        // While it leaves, too.
        val height = composeRule.onNodeWithText("1 too many").getBoundsInRoot().height
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { tooMany.intValue = 0 }
        composeRule.mainClock.advanceTimeUntil {
            composeRule.onNodeWithText("1 too many").getBoundsInRoot().height < height
        }
        assertEquals(
            announced,
            live
                .assertCountEquals(1)
                .fetchSemanticsNodes()
                .single()
                .id,
        )

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        live.assertCountEquals(0)
    }

    @Test
    fun `without a refusal there is no line`() {
        setLine(null)

        composeRule.onNodeWithText(waitingText).assertDoesNotExist()
    }

    @Test
    fun `it passes the accessibility checks`() {
        setLine(waiting)

        composeRule.assertAccessible()
    }

    private fun forwardEvents(sheet: ForwardSheet): List<ChatEvent> {
        val events = mutableListOf<ChatEvent>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ForwardBottomSheet(
                    sheet = sheet,
                    comment = ComposerText(FormattedText.Empty),
                    onEvent = { events += it },
                )
            }
        }
        composeRule.waitForIdle()
        return events
    }

    private fun shareEvents(sheet: ShareSheet): List<ShareEvent> {
        val events = mutableListOf<ShareEvent>()
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                ShareBottomSheet(sheet = sheet, comment = ComposerText(FormattedText.Empty), onEvent = { events += it })
            }
        }
        composeRule.waitForIdle()
        return events
    }

    private fun List<ChatEvent>.sends() = filter { it == ForwardEvent.CheckSend || it == ForwardEvent.Send }

    private fun List<ShareEvent>.shareSends() = filter { it == ShareEvent.CheckSend || it == ShareEvent.Send }

    @Test
    fun `tapping the forward sheet's Send asks for the check, not for the send`() {
        val events = forwardEvents(ForwardPreviewData.withSelection)

        composeRule.onNodeWithText(string(R.string.forward_send)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<ChatEvent>(ForwardEvent.CheckSend), events.sends())
    }

    @Test
    fun `a cleared forward sheet sends once it has hidden`() {
        val events = forwardEvents(ForwardPreviewData.withSelection.copy(isCleared = true))

        assertEquals(listOf<ChatEvent>(ForwardEvent.Send), events.sends())
    }

    @Test
    fun `a refused forward sheet shows the line above the comment and sends nothing`() {
        val events = forwardEvents(ForwardPreviewData.withSelection.copy(refusal = waiting))

        composeRule.onNodeWithText(waitingText).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.forward_comment)).assertIsDisplayed()
        assertEquals(emptyList<ChatEvent>(), events.sends())
    }

    @Test
    fun `tapping the share sheet's Send asks for the check, not for the send`() {
        val events = shareEvents(SharePreviewData.photosToTwoChats)

        composeRule.onNodeWithText(string(R.string.share_send)).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<ShareEvent>(ShareEvent.CheckSend), events.shareSends())
    }

    @Test
    fun `a cleared share sheet sends once it has hidden`() {
        val events = shareEvents(SharePreviewData.photosToTwoChats.copy(isCleared = true))

        assertEquals(listOf<ShareEvent>(ShareEvent.Send), events.shareSends())
    }

    @Test
    fun `a refused share sheet shows the line and sends nothing`() {
        val events = shareEvents(SharePreviewData.photosToTwoChats.copy(refusal = waiting))

        composeRule.onNodeWithText(waitingText).assertIsDisplayed()
        assertEquals(emptyList<ShareEvent>(), events.shareSends())
    }
}
