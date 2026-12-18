package dev.kyralabs.pingogram.feature.chat.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.core.ui.transition.ProvideSharedTransitionScope
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaViewerBounds
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentPreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.BubblePreviewData
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * While a photo flies between its bubble and the media viewer, its place in the bubble is drawn empty: nothing in the
 * bubble's color shows there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MediaInTransformTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var viewerShown by mutableStateOf(false)

    @Test
    fun `no bubble color shows in the photo's place while the photo flies back`() {
        setScreen(caption = CAPTION)
        viewerShown = true
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        viewerShown = false
        repeat(CLOSING_FRAMES) { composeRule.mainClock.advanceTimeByFrame() }
        val photo = composeRule.onNodeWithContentDescription(photoLabel(), useUnmergedTree = true).bounds()
        val caption = composeRule.onNodeWithText(CAPTION, useUnmergedTree = true).bounds()
        val window = composeRule.onRoot().captureToImage().toPixelMap()
        val y = photo.center.y.toInt()
        // Between the photo and its caption: the bubble's container. Beside the bubble: what lies behind it.
        val container = window[photo.center.x.toInt(), ((photo.bottom + caption.top) / 2).toInt()]
        val behind = window[(photo.left / 2).toInt(), y]
        val place = window[photo.center.x.toInt(), y]

        assertNotEquals("The photo's place is the bubble's color, $container", container, place)
        assertEquals("The photo's place shows what lies behind the bubble", behind, place)
    }

    /**
     * The conversation with an outgoing photo [MESSAGE] above [caption], and over it a page of the viewer that shares
     * the photo while [viewerShown], in the app's shared transition scopes.
     */
    private fun setScreen(caption: String) {
        val bubble =
            ChatPreviewData.bubble(
                id = MESSAGE,
                text = caption,
                time = "8:45 PM",
                isOutgoing = true,
                status = OutgoingStatus.Read,
                content = ContentPreviewData.photo(minithumbnail = null),
                contentLabel = UiText.resource(UiR.string.preview_photo),
            )
        val state = BubblePreviewData.groupedBubbles.copy(content = ChatPreviewData.content(bubble))
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                SharedTransitionLayout {
                    ProvideSharedTransitionScope(this) {
                        Box(Modifier.fillMaxSize()) {
                            AnimatedVisibility(visible = true, label = "conversation") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    ChatScreen(state = state, onEvent = {}, onBack = {})
                                }
                            }
                            AnimatedVisibility(visible = viewerShown, label = "viewer") {
                                ProvideNavAnimatedVisibilityScope(this) {
                                    Box(Modifier.size(PAGE).testTag(VIEWER_PAGE).sharedMediaViewerBounds(MESSAGE))
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.bounds() = fetchSemanticsNode().boundsInRoot

    private fun photoLabel(): String = composeRule.activity.getString(UiR.string.preview_photo)

    private companion object {
        const val MESSAGE = 26L
        const val CAPTION = "The pier at dawn"
        const val VIEWER_PAGE = "viewer_page"
        const val CLOSING_FRAMES = 2

        val PAGE = 120.dp
    }
}
