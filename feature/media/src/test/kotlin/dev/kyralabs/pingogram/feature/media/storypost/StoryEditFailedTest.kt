package dev.kyralabs.pingogram.feature.media.storypost

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.ui.COMPACT
import dev.kyralabs.pingogram.feature.media.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * New story with a photo whose edit could not be applied (`docs/adr/0054-photo-editor.md` §2): the screen says so while
 * "Next" waits, a tap on the photo edits it again, and its tile says it too when another photo is shown.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class StoryEditFailedTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<NewStoryEvent>()
    private val edits =
        SemanticsMatcher("edits again") { it.config.getOrNull(SemanticsActions.OnClick)?.label == AGAIN }

    private fun setScreen(state: NewStoryUiState) =
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) { NewStoryScreen(state, onEvent = events::add, canEdit = true) }
        }

    @Test
    fun `the line says it and Next waits, and a tap on the photo or its tile edits it again`() {
        setScreen(NewStoryPreviewData.editFailed)

        composeRule.onNodeWithText(FAILED).assertIsDisplayed()
        // The line takes its place.
        composeRule.onNodeWithText(NOTE, substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Next").assertIsNotEnabled()
        val photos = composeRule.onAllNodes(edits and hasContentDescription(PHOTO)).assertCountEquals(2)
        photos[0].performClick()
        photos[1].performClick()
        composeRule.runOnIdle { assertEquals(List(2) { NewStoryEvent.Edit("photo2.jpg") }, events) }
    }

    @Test
    fun `with another photo shown, the photo's tile says it`() {
        setScreen(NewStoryPreviewData.editFailed.copy(selected = "photo1.jpg"))

        composeRule.onNodeWithText(FAILED).assertIsDisplayed()
        composeRule.onAllNodes(edits).assertCountEquals(0)
        composeRule.onNode(hasContentDescription(PHOTO) and hasClickAction()).performClick()
        composeRule.runOnIdle { assertEquals(listOf<NewStoryEvent>(NewStoryEvent.Select("photo2.jpg")), events) }
    }

    @Test
    fun `without a failed edit there is no line, and a tap on the photo does nothing`() {
        setScreen(NewStoryPreviewData.edited)

        composeRule.onNodeWithText(FAILED).assertDoesNotExist()
        composeRule.onNodeWithText(NOTE, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Next").assertIsEnabled()
        composeRule.onAllNodes(edits).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = LOW, fontScale = 2f)
    fun `in a low window at a large font, without room for the photo, its tile edits it again`() {
        setScreen(NewStoryPreviewData.editFailed)

        composeRule.onNode(edits and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()
        composeRule.runOnIdle { assertEquals(listOf<NewStoryEvent>(NewStoryEvent.Edit("photo2.jpg")), events) }
    }

    @Test
    fun `it passes the accessibility checks`() {
        setScreen(NewStoryPreviewData.editFailed)

        composeRule.assertAccessible()
    }

    private companion object {
        const val FAILED = "Couldn't apply your edits. Tap the photo to try again or undo them."
        const val NOTE = "Picked with Android's photo picker"
        const val PHOTO = "Photo 2 of 4, edits not applied"
        const val AGAIN = "Edit again"

        /** A small phone in landscape. */
        const val LOW = "w800dp-h360dp-land-xhdpi"
    }
}
