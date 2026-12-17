package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.transition.ProvideNavAnimatedVisibilityScope
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the viewer leaves until its way in has settled (`docs/audit/smoothness-audit-2026-12.md`, F8 and F10): the
 * player's surface, the pages beside the shown one, the bottom bar that `OpenMediaBenchmark` waits for, and the
 * neighbouring items themselves with the position among the chat's media (ADR 0052, PR 1).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class ViewerEnterTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** Shows the viewer on [state] as a destination coming in, its first frame drawn and the clock held there. */
    private fun comeIn(
        state: MediaViewerUiState,
        onEvent: (MediaViewerEvent) -> Unit = {},
    ) {
        composeRule.mainClock.autoAdvance = false
        val enter = MutableTransitionState(false).apply { targetState = true }
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                AnimatedVisibility(visibleState = enter) {
                    ProvideNavAnimatedVisibilityScope(this) {
                        MediaViewerScreen(
                            state = state,
                            onEvent = onEvent,
                            onBack = {},
                            videoSurface = { modifier -> Box(modifier.testTag(SURFACE)) },
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun settle() {
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
    }

    @Test
    fun `the player's surface comes once the way in has settled`() {
        comeIn(MediaPreviewData.video)

        composeRule.onNodeWithTag(SURFACE, useUnmergedTree = true).assertDoesNotExist()

        settle()
        composeRule.onNodeWithTag(SURFACE, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the page beside the shown one is composed once the way in has settled`() {
        comeIn(MediaPreviewData.photo)

        nextPage().assertDoesNotExist()

        settle()
        nextPage().assertExists()
    }

    @Test
    fun `the tag the benchmark waits for shows once the way in has settled`() {
        comeIn(MediaPreviewData.photo)

        composeRule.onNodeWithTag(MEDIA_VIEWER_SETTLED_TEST_TAG, useUnmergedTree = true).assertDoesNotExist()

        settle()
        composeRule.onNodeWithTag(MEDIA_VIEWER_SETTLED_TEST_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `only the opened item shows until the way in has settled, then its neighbours and its position`() {
        // The photo between a video and a GIF: 4 of 120, its neighbours 3 and 5.
        val photo = MediaPreviewData.photo
        val items = persistentListOf(photo.items[1], photo.items[0], photo.items[2])
        val state = photo.copy(items = items, currentIndex = 1)
        val events = mutableListOf<MediaViewerEvent>()
        comeIn(state, onEvent = events::add)

        page("Photo, Ada Lovelace").assertExists()
        page("Video, ").assertDoesNotExist()
        page(" of 120").assertDoesNotExist()
        composeRule.onNode(hasText(" of 120", substring = true), useUnmergedTree = true).assertDoesNotExist()

        settle()
        // The pager keeps the opened photo by its key: it is still the page shown, and the only one settled on.
        page("Photo, 4 of 120").assertLeftPositionInRootIsEqualTo(0.dp)
        page("Video, 3 of 120").assertExists()
        composeRule.onNode(hasText("4 of 120"), useUnmergedTree = true).assertExists()
        val settled = events.filterIsInstance<MediaViewerEvent.PageSettled>().map { it.messageId }.distinct()
        assertEquals(listOf(photo.items[0].messageId), settled)
    }

    /** The page whose description has [text]: its kind, its position once known, its sender and date. */
    private fun page(text: String) =
        composeRule.onNode(hasContentDescription(text, substring = true), useUnmergedTree = true)

    /** The page after the photo's, by its description, which starts with its kind and position. */
    private fun nextPage() =
        composeRule.onNode(hasContentDescription("4 of 120", substring = true), useUnmergedTree = true)

    private companion object {
        const val SURFACE = "video_surface"
    }
}
