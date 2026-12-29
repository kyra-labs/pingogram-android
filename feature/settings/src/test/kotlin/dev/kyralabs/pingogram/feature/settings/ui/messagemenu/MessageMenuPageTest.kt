package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FileUpload
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.sticker.AnimatedStickers
import dev.kyralabs.pingogram.core.ui.sticker.LocalAnimatedStickers
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.COMPACT
import dev.kyralabs.pingogram.feature.settings.ui.ComponentActivityRegistration
import dev.kyralabs.pingogram.feature.settings.ui.FONT_SCALE_200
import dev.kyralabs.pingogram.feature.settings.ui.setAnimatorDurationScale
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The Message menu page's choices: how they are read, what a tap does, and when their phones move. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MessageMenuPageTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(MessageMenuPageUiState(MessageMenuStyle.NextToMessage))
    private val events = mutableListOf<MessageMenuPageEvent>()
    private val ticks = mutableListOf<HapticFeedbackType>()
    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }

    @After
    fun animationsOn() = setAnimatorDurationScale(1f)

    private fun setPage(stickers: AnimatedStickers? = null) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(
                    LocalHapticFeedback provides haptics,
                    LocalAnimatedStickers provides stickers,
                ) {
                    MessageMenuPage(
                        state = state,
                        onEvent = {
                            events += it
                            state = state.after(it)
                        },
                        onBack = {},
                    )
                }
            }
        }

    private fun MessageMenuPageUiState.after(event: MessageMenuPageEvent) =
        when (event) {
            is MessageMenuPageEvent.SetStyle -> {
                copy(style = event.style)
            }

            is MessageMenuPageEvent.SetShown -> {
                val off = if (event.shown) switchedOff - event.item else switchedOff + event.item
                copy(switchedOff = off.toImmutableSet())
            }
        }

    private fun string(
        @StringRes id: Int,
    ) = RuntimeEnvironment.getApplication().getString(id)

    private val isChoice = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun choice(
        @StringRes name: Int,
    ) = composeRule.onNode(isChoice and hasContentDescription(string(name)))

    private val beside get() = choice(R.string.settings_message_menu_next_to_message)
    private val bottom get() = choice(R.string.settings_message_menu_from_bottom)

    /** Picks "From the bottom" as a screen reader does: without a tap's ripple, which would show over the phone. */
    private fun pick() = bottom.performSemanticsAction(SemanticsActions.OnClick)

    private fun pixels() =
        with(bottom.captureToImage().asAndroidBitmap()) {
            IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()
        }

    /** The pictures of the choice "From the bottom" in each frame of the next second. */
    private fun frames() =
        List(FRAMES) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            pixels()
        }

    @Test
    fun `one radio group reads each choice with its name and its text`() {
        setPage()

        val group = SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)
        composeRule.onAllNodes(isChoice and hasAnyAncestor(group)).assertCountEquals(2)
        val spoken = beside.fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(
            listOf(
                string(R.string.settings_message_menu_next_to_message),
                string(R.string.settings_message_menu_next_to_message_text),
            ),
            spoken,
        )
        bottom.assert(hasContentDescription(string(R.string.settings_message_menu_from_bottom_text)))
        // The text below is what the chosen button already said.
        composeRule.onNodeWithText(string(R.string.settings_message_menu_next_to_message_text)).assertDoesNotExist()
        composeRule.assertAccessible()
    }

    @Test
    fun `picking the other choice saves it with a tick, picking it again does neither`() {
        setPage()
        beside.assertIsSelected()

        bottom.performClick()
        beside.assertIsNotSelected()
        bottom.assertIsSelected().performClick()

        assertEquals(listOf(MessageMenuPageEvent.SetStyle(MessageMenuStyle.FromBottom)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), ticks)
    }

    @Test
    fun `the footer says when the menu always opens from the bottom`() {
        setPage()

        composeRule.onNodeWithText(string(R.string.settings_message_menu_info)).performScrollTo().assertExists()
    }

    private val isSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    private fun switchOf(item: MessageMenuItem) = composeRule.onNode(isSwitch and hasText(string(item.nameRes)))

    /** The switches' names, from the top down. */
    private fun switches() =
        composeRule.onAllNodes(isSwitch).fetchSemanticsNodes().sortedBy { it.positionInRoot.y }.map { node ->
            node.config[SemanticsProperties.Text].first().text
        }

    @Test
    fun `each action has a switch in the menu's order, on until it is switched off`() {
        setPage()

        assertEquals(MessageMenuItem.entries.map { string(it.nameRes) }, switches())
        MessageMenuItem.entries.forEach { switchOf(it).assertIsOn() }
        composeRule.assertAccessible()
    }

    @Test
    fun `a tap on an action's row switches it off, and on again`() {
        setPage()

        switchOf(MessageMenuItem.Copy).performScrollTo().performClick()
        switchOf(MessageMenuItem.Copy).assertIsOff()
        switchOf(MessageMenuItem.Forward).assertIsOn()
        switchOf(MessageMenuItem.Copy).performClick()
        switchOf(MessageMenuItem.Copy).assertIsOn()

        val expected = listOf(false, true).map { MessageMenuPageEvent.SetShown(MessageMenuItem.Copy, it) }
        assertEquals(expected, events)
    }

    @Test
    fun `Reactions and Seen by say what else they are for`() {
        setPage()

        switchOf(MessageMenuItem.Reactions).assert(hasText(string(R.string.settings_message_menu_reactions_summary)))
        switchOf(MessageMenuItem.SeenBy).assert(hasText(string(R.string.settings_message_menu_seen_by_summary)))
    }

    @Test
    fun `while messages cannot be listened to there is no switch for Listen`() {
        state = state.copy(listens = false)
        setPage()

        assertEquals((MessageMenuItem.entries - MessageMenuItem.Listen).map { string(it.nameRes) }, switches())
    }

    @Test
    fun `when the menu opens from the bottom stays with the choice, what More is comes below the switches`() {
        setPage()

        val aboutChoice = composeRule.onNodeWithText(string(R.string.settings_message_menu_info)).getBoundsInRoot()
        val aboutMore =
            composeRule.onNodeWithText(string(R.string.settings_message_menu_actions_info)).getBoundsInRoot()
        assertTrue(aboutChoice.top >= beside.getBoundsInRoot().bottom)
        assertTrue(aboutChoice.bottom <= switchOf(MessageMenuItem.Reactions).getBoundsInRoot().top)
        assertTrue(aboutMore.top >= switchOf(MessageMenuItem.Report).getBoundsInRoot().bottom)
    }

    @Test
    fun `the phone stays still until it is picked, plays once each time and rests open again`() {
        state = state.copy(style = MessageMenuStyle.FromBottom)
        setPage()
        composeRule.mainClock.autoAdvance = false
        val open = pixels()
        assertTrue("it moves by itself", frames().all { it == open })

        repeat(2) {
            pick()
            val moving = frames()
            assertTrue("it doesn't move", moving.toSet().size > FRAMES / 4)
            composeRule.mainClock.advanceTimeBy(REST)
            composeRule.waitForIdle()
            assertEquals("it doesn't rest open", open, pixels())
        }
    }

    @Test
    fun `with animations off the phone stays still`() {
        setAnimatorDurationScale(0f)

        assertStaysStill(stickers = null)
    }

    @Test
    fun `while power saving holds animations still, so does the phone`() =
        assertStaysStill(AnimatedStickers(NoFiles, decoder = { null }, still = MutableStateFlow(true)))

    private fun assertStaysStill(stickers: AnimatedStickers?) {
        state = state.copy(style = MessageMenuStyle.FromBottom)
        setPage(stickers)
        composeRule.mainClock.autoAdvance = false
        val open = pixels()

        pick()

        assertTrue(frames().all { it == open })
    }

    private fun switchOff(vararg items: MessageMenuItem) {
        state = state.copy(switchedOff = items.toList().toImmutableSet())
        composeRule.waitForIdle()
    }

    @Test
    fun `the phones lose their reactions with the switch, and get them back`() {
        setPage()
        val open = pixels()
        composeRule.mainClock.autoAdvance = false

        switchOff(MessageMenuItem.Reactions)
        assertTrue("it changes at once", frames().toSet().size > FRAMES / 10)
        assertNotEquals(open, pixels())

        switchOff()
        composeRule.mainClock.advanceTimeBy(REST)
        composeRule.waitForIdle()
        assertEquals(open, pixels())
    }

    @Test
    fun `the phones show More the same way however many actions are off`() {
        setPage()
        val open = pixels()

        switchOff(MessageMenuItem.Copy)
        val more = pixels()
        assertNotEquals(open, more)

        switchOff(MessageMenuItem.Copy, MessageMenuItem.Edit, MessageMenuItem.Report)
        assertEquals(more, pixels())
    }

    @Test
    fun `with animations off the phones change at once`() {
        setAnimatorDurationScale(0f)
        setPage()
        val open = pixels()
        composeRule.mainClock.autoAdvance = false

        switchOff(MessageMenuItem.Reactions, MessageMenuItem.Copy)

        val frames = frames().drop(1)
        assertEquals(1, frames.toSet().size)
        assertNotEquals(open, frames.first())
    }

    @Test
    @Config(fontScale = FONT_SCALE_200)
    fun `at 200 percent font scale the choices stand below each other`() {
        setPage()

        assertTrue(bottom.getBoundsInRoot().top >= beside.getBoundsInRoot().bottom)
        composeRule.assertAccessible()
    }

    @Test
    @Config(qualifiers = "w220dp-h640dp-xxhdpi")
    fun `where a name does not fit in two lines the choices stand below each other`() {
        setPage()

        assertTrue(bottom.getBoundsInRoot().top >= beside.getBoundsInRoot().bottom)
    }

    @Test
    fun `beside each other, the choices' radio buttons are at one height`() {
        setPage()

        assertEquals(beside.getBoundsInRoot().bottom, bottom.getBoundsInRoot().bottom)
        assertEquals(beside.getBoundsInRoot().top, bottom.getBoundsInRoot().top)
    }

    private companion object {
        /** A second at 60 frames. */
        const val FRAMES = 60
        const val REST = 2_000L
    }
}

/** No sticker shows here, so none asks for its file. */
private object NoFiles : FileRepository {
    override fun observe(fileId: Int) = emptyFlow<FileState>()

    override fun observeUpload(fileId: Int) = emptyFlow<FileUpload>()

    override suspend fun download(
        fileId: Int,
        priority: DownloadPriority,
    ) = error("no files here")

    override suspend fun cancelDownload(fileId: Int) = error("no files here")

    override suspend fun cancelShownDownload(fileId: Int) = error("no files here")
}
