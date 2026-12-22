package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where focus goes as a flown media lands (`docs/adr/0053-media-viewer-flight.md`, decision 10): the bubble's media
 * takes it when the landing starts, and gives it up for good once focus moves on. The scene's bubble has no semantics
 * of its own, so the focused node is found by its `Focused` state in the unmerged tree and told by its bounds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class MediaFlightLandingFocusTest : MediaFlightSceneTest() {
    /** The scene, its media flown to the page and at rest there. */
    private fun open() {
        pageShown = true
        show()
        depart()
        stepUntil({ flight.phase == MediaFlightPhase.Open })
        step()
    }

    private fun land(): Boolean = composeRule.runOnIdle { flight.land {} }

    /** The bounds in the scene of every node that reports itself focused, in the unmerged tree. */
    private fun focusedBounds(): List<Rect> =
        composeRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.boundsInWindow.translate(-origin) }

    private fun assertMediaFocused() {
        val focused = focusedBounds()
        assertEquals("focused: $focused", 1, focused.size)
        assertEquals(BUBBLE.left, focused.single().left, NEAR_PX)
        assertEquals(BUBBLE.top, focused.single().top, NEAR_PX)
        assertEquals(BUBBLE.right, focused.single().right, NEAR_PX)
        assertEquals(BUBBLE.bottom, focused.single().bottom, NEAR_PX)
    }

    @Test
    fun `landing puts focus on the bubble's media at once, before the next frame`() {
        open()

        assertTrue(land())

        assertMediaFocused()
        step()
        assertMediaFocused()
    }

    @Test
    fun `before landing the bubble's media is not focused`() {
        open()

        assertEquals(emptyList<Rect>(), focusedBounds())
    }

    @Test
    fun `landing without a bubble for the message returns false and focuses nothing`() {
        open()
        bubbleShown = false
        // The removal is applied in the second frame after the write, on this clock.
        repeat(2) { step() }

        assertFalse(land())

        assertEquals(emptyList<Rect>(), focusedBounds())
        repeat(HANDFUL) { step() }
        assertEquals(emptyList<Rect>(), focusedBounds())
    }

    @Test
    fun `once focus is elsewhere the media is not focused and focus traversal does not reach it again`() {
        focusableShown = true
        open()
        land()
        assertMediaFocused()
        stepUntil({ flight.phase == MediaFlightPhase.Idle })

        composeRule.onNodeWithTag(FOCUSABLE).performSemanticsAction(SemanticsActions.RequestFocus)

        val elsewhere = focusedBounds()
        assertEquals("focused: $elsewhere", 1, elsewhere.size)
        assertEquals(FOCUS_SPOT.left, elsewhere.single().left, NEAR_PX)
        repeat(HANDFUL) {
            composeRule.onNodeWithTag(SCENE).performKeyInput { pressKey(Key.Tab) }
            assertTrue("the media took focus again: ${focusedBounds()}", focusedBounds().none { it.overlaps(BUBBLE) })
        }
    }

    private companion object {
        const val HANDFUL = 5
        const val NEAR_PX = 2f
    }
}
