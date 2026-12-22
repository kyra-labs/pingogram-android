package dev.kyralabs.pingogram.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescriptionExactly
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers
import dev.kyralabs.pingogram.core.tdlib.TdlibClient
import dev.kyralabs.pingogram.core.tdlib.di.TdlibModule
import dev.kyralabs.pingogram.core.ui.transition.MediaFlight
import dev.kyralabs.pingogram.core.ui.transition.MediaFlightPhase
import dev.kyralabs.pingogram.di.DispatchersModule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Where focus goes as a photo flies between its bubble and the media viewer (`docs/adr/0053-media-viewer-flight.md`,
 * decision 10): to the viewer in the first frame of the flight, and back to the photo in its bubble when it lands.
 * The photo's `Focused` state is read in the unmerged tree, where its node reports it.
 */
@HiltAndroidTest
@UninstallModules(TdlibModule::class, DispatchersModule::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = COMPACT)
class MediaViewerFlightFocusTest : MediaViewerTransitionScaffold() {
    @BindValue
    @JvmField
    val tdlibClient: TdlibClient = tdlib

    @BindValue
    @JvmField
    @field:Dispatcher(PingogramDispatchers.Default)
    val defaultDispatcher: CoroutineDispatcher = Dispatchers.Main

    @BindValue
    @JvmField
    @field:Dispatcher(PingogramDispatchers.IO)
    val ioDispatcher: CoroutineDispatcher = Dispatchers.Main

    @BindValue
    @JvmField
    @field:ApplicationScope
    val boundApplicationScope: CoroutineScope = applicationScope

    private val focused = SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)

    private fun focusedNodes() = composeRule.onAllNodes(focused, useUnmergedTree = true).fetchSemanticsNodes()

    /** The photo in the newest bubble: the unmerged node with the photo's description, inside that bubble. */
    private fun bubblePhoto(): SemanticsNode {
        val bubble = newestPhotoBubble().boundsInRoot
        return composeRule
            .onAllNodes(hasContentDescriptionExactly(string(UiR.string.preview_photo)), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .single { bubble.contains(it.boundsInRoot.center) }
    }

    private fun back() = composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun `opening a flown photo focuses the viewer a frame before placing it and clears the conversation`() {
        showConversation(MediaFlight())

        composeRule.runOnUiThread { openAction(newestPhotoBubble()).action() }
        frames(1)
        composeRule.onAllNodes(viewerPage).assertCountEquals(0)
        assertEquals("focused in frame 1, before the viewer exists", 0, focusedNodes().size)
        frames(1)
        assertFalse("the viewer is placed in frame 2", placed(viewerPage))
        assertEquals("focus arrives in frame 2, one frame before the viewer is placed", 1, focusedNodes().size)
        frames(1)
        assertTrue("the viewer is not placed in frame $VIEWER_PLACED_FRAME", placed(viewerPage))

        val nodes = focusedNodes()
        assertEquals("focused: ${nodes.map { it.boundsInRoot }}", 1, nodes.size)
        val page = composeRule.onNode(viewerPage).fetchSemanticsNode().boundsInRoot
        val bounds = nodes.single().boundsInRoot
        assertTrue("$bounds does not contain the viewer's page $page", bounds.covers(page))
        assertEquals(0, bubbleNodes())
    }

    @Test
    fun `closing a flown photo puts focus on the photo in its bubble one frame after back`() {
        val flight = MediaFlight()
        showFlownViewer(flight)

        back()
        frames(1)

        assertEquals(0, composeRule.onAllNodes(viewerPage).fetchSemanticsNodes().size)
        val photo = bubblePhoto()
        assertTrue("the photo is not focused: ${focusedNodes().map { it.boundsInRoot }}", photo.isFocused())
        flightFrames(flight, mutableListOf(), until = { flight.phase == MediaFlightPhase.Idle }, limit = CLOSE_FRAMES)
        assertEquals(MediaFlightPhase.Idle, flight.phase)
        assertTrue("the photo lost focus when the flight ended", bubblePhoto().isFocused())
    }

    private fun Rect.covers(other: Rect) =
        left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

    private fun SemanticsNode.isFocused() = config.getOrNull(SemanticsProperties.Focused) == true
}

private const val COMPACT = "w411dp-h891dp-xxhdpi"

/** The viewer exists, unplaced, from frame 2 of a flight, is measured ahead then, and is placed in frame 3. */
private const val VIEWER_PLACED_FRAME = 3
