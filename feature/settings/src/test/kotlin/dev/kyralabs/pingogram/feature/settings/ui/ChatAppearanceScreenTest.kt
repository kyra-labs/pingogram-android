package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.height
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.BubbleCorners
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaper
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.model.WallpaperImage
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Chat appearance page's events: "Wallpaper" opens the wallpaper page, and the sliders are named, state their value
 * and move through their steps (`docs/DESIGN_SYSTEM.md` §5, §9).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ChatAppearanceScreenTest {
    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<ChatAppearanceEvent>()
    private var wallpaperOpened = 0
    private val performedHaptics = mutableListOf<HapticFeedbackType>()
    private val haptics =
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                performedHaptics += hapticFeedbackType
            }
        }

    private var appearance by mutableStateOf(ChatAppearance())

    /** The page on [shown], which follows the picks of a header and of group bubbles. */
    private fun setScreen(
        shown: ChatAppearance = ChatAppearance(),
        account: AccountWallpapers = AccountWallpapers(),
    ) {
        appearance = shown
        composeRule.setContent {
            PingogramTheme(dynamicColor = false, chat = appearance) {
                CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                    ChatAppearanceScreen(
                        state = ChatAppearanceUiState.Content(appearance, account),
                        onEvent = {
                            events += it
                            appearance = appearance.after(it)
                        },
                        onOpenWallpaper = { wallpaperOpened++ },
                        onBack = {},
                    )
                }
            }
        }
    }

    private fun ChatAppearance.after(event: ChatAppearanceEvent) =
        when (event) {
            is ChatAppearanceEvent.SetChatHeaderStyle -> copy(headerStyle = event.style)
            is ChatAppearanceEvent.SetGroupBubbles -> copy(groupBubbles = event.bubbles)
            else -> this
        }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    /** The radio button chosen by its picture and called [name]. */
    private fun choice(name: Int) =
        composeRule.onNode(
            hasContentDescription(string(name)) and
                SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton),
        )

    /** That [name] is the chosen one, and is read with its [text]. */
    private fun assertChosen(
        name: Int,
        text: Int,
    ) {
        choice(name).performScrollTo().assertIsSelected().assert(hasContentDescription(string(text)))
    }

    private fun SemanticsNodeInteraction.pixels() =
        with(captureToImage().asAndroidBitmap()) {
            IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()
        }

    /** The row of a switch: the node with the switch's role and [title]. */
    private fun switchRow(title: Int) =
        composeRule.onNode(
            hasText(string(title)) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
        )

    @Test
    fun `the chat header is compact by default and chosen by its picture`() {
        setScreen()

        assertChosen(R.string.settings_chat_header_compact, R.string.settings_chat_header_compact_summary)
        choice(R.string.settings_chat_header_detailed)
            .performScrollTo()
            .assert(hasContentDescription(string(R.string.settings_chat_header_detailed_summary)))
            .performClick()

        assertEquals(listOf(ChatAppearanceEvent.SetChatHeaderStyle(ChatHeaderStyle.Detailed)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), performedHaptics)
        assertChosen(R.string.settings_chat_header_detailed, R.string.settings_chat_header_detailed_summary)
    }

    @Test
    fun `group bubbles are chosen by their pictures`() {
        setScreen()

        assertChosen(R.string.settings_group_bubbles_default, R.string.settings_group_bubbles_default_summary)
        choice(R.string.settings_group_bubbles_tinted).performScrollTo().performClick()
        assertChosen(R.string.settings_group_bubbles_tinted, R.string.settings_group_bubbles_tinted_summary)
        choice(R.string.settings_group_bubbles_vivid).performClick()
        assertChosen(R.string.settings_group_bubbles_vivid, R.string.settings_group_bubbles_vivid_summary)

        val picked = listOf(GroupBubbles.Tinted, GroupBubbles.Vibrant)
        assertEquals(picked.map { ChatAppearanceEvent.SetGroupBubbles(it) }, events)
        composeRule.assertAccessible()
    }

    @Test
    fun `quick picks end as the page looks when it opens on the last one`() {
        setScreen(ChatAppearance(groupBubbles = GroupBubbles.Vibrant))
        val vibrant = choice(R.string.settings_group_bubbles_vivid).performScrollTo()
        val opened = vibrant.pixels()
        appearance = ChatAppearance()
        composeRule.waitForIdle()
        assertNotEquals(opened, vibrant.pixels())

        composeRule.mainClock.autoAdvance = false
        // As a screen reader picks, without a tap's ripple over the picture.
        listOf(R.string.settings_group_bubbles_tinted, R.string.settings_group_bubbles_vivid).forEach {
            choice(it).performSemanticsAction(SemanticsActions.OnClick)
            composeRule.mainClock.advanceTimeByFrame()
        }
        composeRule.mainClock.autoAdvance = true

        assertEquals(opened, vibrant.pixels())
    }

    @Test
    fun `the pictures stand beside each other, their radio buttons at one height`() {
        setScreen()

        PictureNames.forEach { names ->
            val bounds = names.map { choice(it).getBoundsInRoot() }
            assertEquals(1, bounds.map { it.top }.distinct().size)
            assertEquals(1, bounds.map { it.bottom }.distinct().size)
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font scale the pictures stand below each other`() {
        setScreen()

        PictureNames.forEach { names ->
            val bounds = names.map { choice(it).getBoundsInRoot() }
            bounds.zipWithNext { above, below -> assertTrue(below.top >= above.bottom) }
        }
    }

    @Test
    @Config(fontScale = 2f)
    fun `at 200 percent font scale the text stands with the chosen picture, and goes with the choice`() {
        setScreen()
        val names = PictureNames.last()
        assertEquals(R.string.settings_group_bubbles_default, names.first())

        names.forEach { chosen ->
            choice(chosen).performScrollTo().performClick()
            val heights = names.associateWith { choice(it).getUnclippedBoundsInRoot().height }
            val others = (heights - chosen).values
            assertEquals("the others keep room for a text", 1, others.distinct().size)
            assertTrue("no text under the chosen one", heights.getValue(chosen) > others.first())
        }
        // Its button already says it.
        composeRule.onNodeWithText(string(R.string.settings_group_bubbles_vivid_summary)).assertDoesNotExist()
        composeRule.assertAccessible()
    }

    @Test
    fun `shouts are on by default, with a preview screen readers skip, and the row turns them off`() {
        setScreen()

        switchRow(R.string.settings_shouts).performScrollTo().assertIsOn()
        composeRule.onNodeWithText(string(R.string.settings_shouts_sample)).assertDoesNotExist()
        composeRule
            .onNodeWithText(string(R.string.settings_shouts_sample), useUnmergedTree = true)
            .assertIsDisplayed()
        switchRow(R.string.settings_shouts).performClick()

        assertEquals(listOf(ChatAppearanceEvent.SetShouts(false)), events)
        assertEquals(listOf(HapticFeedbackType.ToggleOff), performedHaptics)
    }

    @Test
    fun `with shouts off the row is off and its preview shows the word in a bubble`() {
        setScreen(ChatAppearance(shouts = false))

        switchRow(R.string.settings_shouts).performScrollTo().assertIsOff().performClick()
        composeRule
            .onNodeWithText(string(R.string.settings_shouts_sample), useUnmergedTree = true)
            .assertIsDisplayed()

        assertEquals(listOf(ChatAppearanceEvent.SetShouts(true)), events)
    }

    @Test
    fun `Wallpaper says what the conversation shows and opens the wallpaper page`() {
        setScreen(ChatAppearance(wallpaper = ChatWallpaper.Secondary))

        composeRule
            .onNodeWithText(string(R.string.settings_chat_wallpaper_secondary))
            .performScrollTo()
        composeRule.onNodeWithText(string(R.string.settings_wallpaper_title)).performScrollTo().performClick()

        assertEquals(1, wallpaperOpened)
    }

    @Test
    fun `with a Telegram wallpaper of the account's, Wallpaper says which kind`() {
        setScreen(account = AccountWallpapers(light = PHOTO, dark = PHOTO))

        composeRule.onNodeWithText(string(R.string.settings_wallpaper_summary_photo)).performScrollTo()
    }

    @Test
    fun `the text size slider states its percentage and saves the step it is set to`() {
        setScreen(ChatAppearance(textScale = 1.1f))

        val slider = composeRule.onNodeWithContentDescription(string(R.string.settings_chat_text_size))
        slider.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "110%"))
        // The last step: 130%.
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(LAST_TEXT_STEP) }

        assertEquals(listOf(ChatAppearanceEvent.SetTextScale(ChatAppearance.MAX_TEXT_SCALE)), events)
        assertEquals(listOf(HapticFeedbackType.SegmentTick), performedHaptics)
    }

    @Test
    fun `the text size slider goes down to 75 percent`() {
        setScreen(ChatAppearance(textScale = 0.8f))

        val slider = composeRule.onNodeWithContentDescription(string(R.string.settings_chat_text_size))
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(1f, 0f..LAST_TEXT_STEP, steps = LAST_TEXT_STEP.toInt() - 1),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }

        assertEquals(listOf(ChatAppearanceEvent.SetTextScale(ChatAppearance.MIN_TEXT_SCALE)), events)
    }

    @Test
    fun `the corners slider names the roundness and steps through the shape scale`() {
        setScreen()

        val slider = composeRule.onNodeWithContentDescription(string(R.string.settings_chat_bubble_corners))
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                string(R.string.settings_chat_corners_extra_large),
            ),
        )
        slider.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(3f, 0f..4f, steps = 3),
            ),
        )
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }

        assertEquals(listOf(ChatAppearanceEvent.SetBubbleCorners(BubbleCorners.Medium)), events)
    }

    private companion object {
        val PHOTO = Wallpaper.Photo(1, WallpaperImage(FileRef(10, 0)), isBlurred = false)

        /** The names of the choices of each setting that is chosen by its picture. */
        val PictureNames =
            listOf(
                listOf(R.string.settings_chat_header_compact, R.string.settings_chat_header_detailed),
                listOf(
                    R.string.settings_group_bubbles_default,
                    R.string.settings_group_bubbles_tinted,
                    R.string.settings_group_bubbles_vivid,
                ),
            )

        /** The index of 130% among 75%, 80%, …, 130%. */
        const val LAST_TEXT_STEP = 11f
    }
}
