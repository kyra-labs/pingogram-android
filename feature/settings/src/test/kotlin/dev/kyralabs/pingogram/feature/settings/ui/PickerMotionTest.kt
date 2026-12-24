package dev.kyralabs.pingogram.feature.settings.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.usecase.OfferedChats
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.focus.FocusChatCandidate
import dev.kyralabs.pingogram.feature.settings.ui.focus.FocusChatChoice
import dev.kyralabs.pingogram.feature.settings.ui.focus.FocusChatPickerContent
import dev.kyralabs.pingogram.feature.settings.ui.focus.FocusChatPickerUiState
import dev.kyralabs.pingogram.feature.settings.ui.folders.ChatFolderEditEvent
import dev.kyralabs.pingogram.feature.settings.ui.folders.FolderChatItem
import dev.kyralabs.pingogram.feature.settings.ui.folders.FolderPickerContent
import dev.kyralabs.pingogram.feature.settings.ui.folders.FolderPickerSide
import dev.kyralabs.pingogram.feature.settings.ui.folders.FolderPickerUiState
import dev.kyralabs.pingogram.feature.settings.ui.lockedchats.LockedChatCandidate
import dev.kyralabs.pingogram.feature.settings.ui.lockedchats.LockedChatsPickerContent
import dev.kyralabs.pingogram.feature.settings.ui.lockedchats.LockedChatsPickerUiState
import dev.kyralabs.pingogram.feature.settings.ui.privacy.exceptions.ExceptionCandidate
import dev.kyralabs.pingogram.feature.settings.ui.privacy.exceptions.ExceptionEntry
import dev.kyralabs.pingogram.feature.settings.ui.privacy.exceptions.ExceptionKey
import dev.kyralabs.pingogram.feature.settings.ui.privacy.exceptions.ExceptionPickerUiState
import dev.kyralabs.pingogram.feature.settings.ui.privacy.exceptions.PrivacyExceptionsPickerContent
import dev.kyralabs.pingogram.feature.settings.ui.shownfirst.ShownFirstCandidate
import dev.kyralabs.pingogram.feature.settings.ui.shownfirst.ShownFirstPickerContent
import dev.kyralabs.pingogram.feature.settings.ui.shownfirst.ShownFirstPickerUiState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The rows of the sheets that pick chats (`docs/DESIGN_SYSTEM.md` §6 "Chat folders"): checkboxes that keep their state
 * and their place as pages load, whose looks and places move on the theme's springs, and at once with reduced motion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PickerMotionTest {
    private val durationScale =
        object : MotionDurationScale {
            override var scaleFactor = 1f
        }

    @get:Rule(order = 0)
    val activityRegistration = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>(effectContext = durationScale)

    private var chats by mutableStateOf(listOf(ADA, GRACE))
    private var picked by mutableStateOf(emptySet<String>())
    private var load by mutableStateOf(OfferedChats.Load(pages = 1))

    /** The folder picker, whose taps pick chats as its view model does. */
    @Composable
    private fun FolderPicker() =
        FolderPickerContent(
            FolderPickerUiState(
                side = FolderPickerSide.Included,
                chats = chats.map { FolderChatItem(idOf(it), it, null, selected = it in picked) }.toImmutableList(),
                load = load,
            ),
        ) { event ->
            if (event is ChatFolderEditEvent.TogglePickedChat) {
                val title = event.chat.title
                picked = if (title in picked) picked - title else picked + title
            }
        }

    /** Every picker on [chats]. */
    private val pickers: List<@Composable () -> Unit> =
        listOf(
            { FolderPicker() },
            {
                val rows = chats.map { FocusChatCandidate(FocusChatChoice(idOf(it), it, null), selected = false) }
                FocusChatPickerContent(FocusChatPickerUiState("", rows.toImmutableList(), load)) {}
            },
            {
                val rows = chats.map { LockedChatCandidate(idOf(it), it, null, selected = false) }
                LockedChatsPickerContent(LockedChatsPickerUiState("", rows.toImmutableList(), load)) {}
            },
            {
                val rows =
                    chats.map {
                        val entry = ExceptionEntry(ExceptionKey(idOf(it), isGroup = false), UiText.Plain(it), null)
                        ExceptionCandidate(entry, isGroup = false, selected = false)
                    }
                PrivacyExceptionsPickerContent(ExceptionPickerUiState("", rows.toImmutableList(), load)) {}
            },
            {
                val rows = chats.map { ShownFirstCandidate(idOf(it), it, null, selected = false) }
                ShownFirstPickerContent(ShownFirstPickerUiState("", rows.toImmutableList(), slots = 2, load)) {}
            },
        )

    private fun setContent(content: @Composable () -> Unit = { FolderPicker() }) =
        composeRule.setContent { PingogramTheme(dynamicColor = false) { content() } }

    private fun row(title: String) =
        composeRule.onNode(
            hasText(title) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox),
        )

    @Test
    fun `a tap picks a chat and another lets it go, each heard as a checkbox's state`() {
        setContent()
        row(ADA).assertIsOff()

        row(ADA).performClick()
        row(ADA).assertIsOn()
        row(GRACE).assertIsOff()

        row(ADA).performClick()
        row(ADA).assertIsOff()
    }

    @Test
    fun `in every picker, a chat keeps its row as pages load around it`() {
        var shown by mutableStateOf(0)
        setContent { pickers[shown]() }

        pickers.indices.forEach { index ->
            chats = listOf(ADA, GRACE)
            shown = index
            val before = listOf(ADA, GRACE).map { row(it).fetchSemanticsNode().id }

            chats = listOf(ALAN, ADA, GRACE, JOAN)

            val after = listOf(ADA, GRACE).map { row(it).fetchSemanticsNode().id }
            assertEquals("picker $index", before, after)
        }
    }

    @Test
    fun `a picked row's color fades in over several frames, and at once with reduced motion`() {
        setContent()
        val animated = framesToSettle({ containerColor() }) { picked = setOf(ADA) }
        durationScale.scaleFactor = 0f
        val reduced = framesToSettle({ containerColor() }) { picked = emptySet() }

        assertTrue("it took $animated frames", animated > 2)
        assertTrue("reduced, it took $reduced frames", reduced <= 1)
    }

    @Test
    fun `the chats a search leaves slide up over several frames, and at once with reduced motion`() {
        setContent()
        val animated = framesToSettle({ top(GRACE) }) { chats = listOf(GRACE) }
        durationScale.scaleFactor = 0f
        val reduced = framesToSettle({ top(GRACE) }) { chats = listOf(ADA, GRACE) }

        assertTrue("it took $animated frames", animated > 2)
        assertTrue("reduced, it took $reduced frames", reduced <= 1)
    }

    @Test
    fun `loading gives way to an error and to no results, which fade into each other`() {
        chats = emptyList()
        load = OfferedChats.Load(isLoading = true)
        setContent()
        assertEquals(listOf(true, false), listOf(isLoadingShown(), isShown(noResults)))

        val animated = framesToSettle({ isLoadingShown() }) { load = OfferedChats.Load(isSearch = true) }
        assertTrue("it took $animated frames", animated > 2)
        assertTrue(isShown(noResults))

        durationScale.scaleFactor = 0f
        val reduced =
            framesToSettle({ isShown(noResults) }) {
                load = OfferedChats.Load(isSearch = true, error = DomainError.Network)
            }
        assertTrue("reduced, it took $reduced frames", reduced <= 1)
        assertTrue(!isShown(noResults) && !isLoadingShown())
    }

    /** How many frames after [change] what [read] sees still changes; it must change at all. */
    private fun <T> framesToSettle(
        read: () -> T,
        change: () -> Unit,
    ): Int {
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        val before = read()
        change()
        composeRule.waitForIdle()
        val seen =
            List(FRAMES) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                read()
            }
        composeRule.mainClock.autoAdvance = true
        assertTrue("nothing changed", seen.last() != before)
        return seen.indexOfLast { it != seen.last() } + 1
    }

    /** The color of Ada's row below its text, where only its container is. */
    private fun containerColor(): Color {
        val pixels = row(ADA).captureToImage().toPixelMap()
        return pixels[pixels.width / 2, pixels.height - 2]
    }

    private fun top(title: String) = row(title).getUnclippedBoundsInRoot().top

    private val noResults get() = string(R.string.settings_chat_folder_picker_no_results)

    private fun isShown(text: String) = composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun isLoadingShown(): Boolean {
        val loading = string(R.string.settings_chat_folder_picker_loading)
        return composeRule.onAllNodes(hasContentDescription(loading)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun string(id: Int) = RuntimeEnvironment.getApplication().getString(id)

    private fun idOf(title: String) = title.hashCode().toLong()

    private companion object {
        const val ADA = "Ada Lovelace"
        const val GRACE = "Grace Hopper"
        const val ALAN = "Alan Turing"
        const val JOAN = "Joan Clarke"

        /** Enough for every spring of the theme to come to rest. */
        const val FRAMES = 90
    }
}
