package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.core.ui.trace.MediaViewerTrace
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaPreviewData
import kotlinx.collections.immutable.toPersistentList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * The media viewer's screen on Robolectric: turning pages, the chrome, leaving with back or a swipe down, zooming, and
 * what screen readers get. The screen is stateless; its events are recorded.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class MediaViewerScreenTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<MediaViewerEvent>()
    private var backs = 0
    private var state by mutableStateOf<MediaViewerUiState>(MediaPreviewData.photo)

    private fun setScreen(
        initial: MediaViewerUiState = MediaPreviewData.photo,
        canPictureInPicture: Boolean = false,
    ) {
        state = initial
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                MediaViewerScreen(
                    state = state,
                    onEvent = { events += it },
                    onBack = { backs++ },
                    canPictureInPicture = canPictureInPicture,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private val settled get() = events.filterIsInstance<MediaViewerEvent.PageSettled>().map { it.messageId }

    private fun backButton(): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(string(R.string.media_back)))

    /** The page of the photo, by its description, which starts with its kind and position. */
    private fun photoPage(): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription("Photo, 3 of 120, Ada Lovelace", substring = true))

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    // Pages

    @Test
    fun `a streaming video's ring has a button that stops it loading`() {
        setScreen(MediaPreviewData.videoStreaming)

        composeRule.onNodeWithContentDescription(string(R.string.media_streaming_cancel)).performClick()

        assertEquals(MediaViewerEvent.CancelStream, events.last())
    }

    @Test
    fun `the pager starts on the current item`() {
        setScreen()

        assertEquals(listOf(1L), settled)
        photoPage().assertIsDisplayed()
    }

    @Test
    fun `swiping turns to the newer and back to the older page`() {
        setScreen()

        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(listOf(1L, 2L), settled)

        composeRule.onRoot().performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(listOf(1L, 2L, 1L), settled)
    }

    @Test
    fun `the page stays on its item when older media loads in front`() {
        setScreen()
        val content = MediaPreviewData.photo
        val older = content.items.first().copy(messageId = 0)

        state =
            content.copy(
                items = (listOf(older) + content.items).toPersistentList(),
                currentIndex = 1,
                count = MediaCount(firstNumber = 2, total = 120),
            )
        composeRule.waitForIdle()

        assertEquals(listOf(1L), settled)
        photoPage().assertIsDisplayed()
    }

    @Test
    fun `screen readers can turn the page`() {
        setScreen()

        photoPage().performCustomAction(string(R.string.media_show_newer))
        composeRule.waitForIdle()

        assertEquals(listOf(1L, 2L), settled)
    }

    @Test
    fun `a tap near the end side turns to the newer page, and near the start side back, the chrome staying`() {
        setScreen()

        composeRule.onRoot().performTouchInput { click(Offset(width * 0.95f, centerY)) }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MILLIS)
        composeRule.waitForIdle()
        assertEquals(listOf(1L, 2L), settled)

        composeRule.onRoot().performTouchInput { click(Offset(width * 0.05f, centerY)) }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MILLIS)
        composeRule.waitForIdle()
        assertEquals(listOf(1L, 2L, 1L), settled)
        backButton().assertIsDisplayed()
    }

    @Test
    fun `screen readers hear a download's progress as it moves`() {
        setScreen(MediaPreviewData.downloading)

        composeRule
            .onNode(hasContentDescription(string(R.string.media_downloading)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "40%"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    // Chrome

    @Test
    fun `tapping the media hides the chrome, and tapping again shows it`() {
        setScreen()
        backButton().assertIsDisplayed()

        photoPage().performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MILLIS)
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasContentDescription(string(R.string.media_back))).assertCountEquals(0)

        photoPage().performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MILLIS)
        composeRule.waitForIdle()
        backButton().assertIsDisplayed()
    }

    @Test
    fun `screen readers show and hide the chrome with a click`() {
        setScreen()

        photoPage().performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onAllNodes(hasContentDescription(string(R.string.media_back))).assertCountEquals(0)
    }

    @Test
    fun `the top bar shows the sender, the date and the position`() {
        setScreen()

        composeRule.onNode(hasText("Ada Lovelace")).assertIsDisplayed()
        composeRule.onNode(hasText("Oct 18, 9:41 AM")).assertIsDisplayed()
        composeRule.onNode(hasText("3 of 120")).assertIsDisplayed()
    }

    @Test
    fun `a video's controls play and pause it`() {
        setScreen(MediaPreviewData.video)

        composeRule.onNode(hasContentDescription(string(R.string.media_pause))).performClick()

        assertTrue(MediaViewerEvent.PlayPause in events)
        composeRule.onNode(hasContentDescription(string(R.string.media_seek))).assertIsDisplayed()
    }

    // Leaving

    @Test
    fun `back leaves`() {
        setScreen()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(1, backs)
    }

    @Test
    fun `with the chrome hidden, the first back gesture leaves, the bars keeping the default behaviour`() {
        setScreen()
        photoPage().performTouchInput { click() }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MILLIS)
        composeRule.waitForIdle()
        val window = composeRule.activity.window
        // Showing the bars by swipe would let the system take the first edge swipe for them, not for back.
        val behavior = WindowCompat.getInsetsController(window, window.decorView).systemBarsBehavior
        val dispatcher = composeRule.activity.onBackPressedDispatcher

        composeRule.runOnUiThread {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, HALF_GESTURE, BackEventCompat.EDGE_LEFT))
            dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertEquals(WindowInsetsControllerCompat.BEHAVIOR_DEFAULT, behavior)
        assertEquals(1, backs)
    }

    @Test
    fun `back closes the viewer through its dismiss, which begins the close section and leaves once`() {
        setScreen()
        ShadowTrace.reset()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
        // Dismissed: the back button, on its way out, closes nothing a second time.
        backButton().performClick()

        assertEquals(1, backs)
        assertEquals(
            listOf(MediaViewerTrace.CLOSE_SECTION),
            ShadowTrace.getCurrentAsyncSections().map { it.sectionName },
        )
    }

    @Test
    fun `the back button leaves`() {
        setScreen()

        backButton().performClick()

        assertEquals(1, backs)
    }

    @Test
    fun `a swipe down past the threshold closes the viewer`() {
        setScreen()

        composeRule.onRoot().performTouchInput { swipeDown(startY = centerY, endY = bottom) }
        composeRule.waitForIdle()

        assertEquals(1, backs)
    }

    @Test
    fun `a video's controls play, move 10 seconds either way and mute`() {
        setScreen(MediaPreviewData.video)

        composeRule.onNodeWithContentDescription("Back 10 seconds").performClick()
        composeRule.onNodeWithContentDescription("Forward 10 seconds").performClick()
        composeRule.onNodeWithContentDescription("Mute").performClick()

        assertTrue(MediaViewerEvent.SeekBy(-10) in events)
        assertTrue(MediaViewerEvent.SeekBy(10) in events)
        assertTrue(MediaViewerEvent.SetMuted(true) in events)
    }

    @Test
    fun `a swipe up on a playing video takes it into picture-in-picture`() {
        setScreen(MediaPreviewData.video, canPictureInPicture = true)

        composeRule.onRoot().performTouchInput { swipeUp(startY = centerY, endY = top) }
        composeRule.waitForIdle()

        assertTrue(MediaViewerEvent.PictureInPicture in events)
        assertEquals(0, backs)
    }

    @Test
    fun `a swipe up on a video that has not started closes the viewer, as a swipe down does`() {
        setScreen(MediaPreviewData.videoWaitingForTap, canPictureInPicture = true)

        composeRule.onRoot().performTouchInput { swipeUp(startY = centerY, endY = top) }
        composeRule.waitForIdle()

        assertEquals(1, backs)
        assertTrue(events.none { it == MediaViewerEvent.PictureInPicture })
    }

    @Test
    fun `a short drag down springs back`() {
        setScreen()

        composeRule.onRoot().performTouchInput {
            swipeDown(startY = centerY, endY = centerY + height * 0.05f, durationMillis = 1_000)
        }
        composeRule.waitForIdle()

        assertEquals(0, backs)
        photoPage().assertIsDisplayed()
    }

    // Zoom

    @Test
    fun `a double tap zooms in, and then swipes pan instead of turning the page`() {
        setScreen()

        photoPage().performTouchInput { doubleClick() }
        composeRule.waitForIdle()
        photoPage().assertStateDescription(string(R.string.media_zoomed_in))

        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(listOf(1L), settled)
        composeRule.onRoot().performTouchInput { swipeDown(startY = centerY, endY = bottom) }
        composeRule.waitForIdle()
        assertEquals(0, backs)
    }

    @Test
    fun `screen readers zoom in and out`() {
        setScreen()

        photoPage().performCustomAction(string(R.string.media_zoom_in))
        composeRule.waitForIdle()
        photoPage().assertStateDescription(string(R.string.media_zoomed_in))

        photoPage().performCustomAction(string(R.string.media_zoom_out))
        composeRule.waitForIdle()
        photoPage().assertStateDescription(null)
    }

    // States

    @Test
    fun `a spoiler shows when tapped`() {
        setScreen(MediaPreviewData.spoiler)
        val page = composeRule.onNode(hasContentDescription("Photo, Spoiler", substring = true))

        assertEquals(
            string(R.string.media_show_spoiler),
            page.fetchSemanticsNode().config[SemanticsActions.OnClick].label,
        )
        page.performTouchInput { click() }
        composeRule.waitForIdle()

        assertTrue(MediaViewerEvent.RevealSpoiler(4) in events)
    }

    @Test
    fun `an error offers to try again`() {
        setScreen(MediaPreviewData.error)

        composeRule.onNode(hasText(string(R.string.media_retry))).performClick()

        assertTrue(MediaViewerEvent.Retry in events)
        backButton().assertIsDisplayed()
    }

    @Test
    fun `deleted media says it is no longer available`() {
        setScreen(MediaPreviewData.unavailable)

        composeRule.onNode(hasText(string(R.string.media_unavailable_title))).assertIsDisplayed()
    }

    // Share and Save

    @Test
    fun `Share and Save send their events`() {
        setScreen(MediaPreviewData.withActions)

        composeRule.onNode(hasContentDescription(string(R.string.media_share))).assertHasClickAction().performClick()
        composeRule.onNode(hasContentDescription(string(R.string.media_save))).assertHasClickAction().performClick()

        assertEquals(listOf(MediaViewerEvent.Share, MediaViewerEvent.Save), events.takeLast(2))
    }

    @Test
    fun `a chat that protects its content shows neither`() {
        setScreen(MediaPreviewData.protectedContent)

        composeRule.onNode(hasContentDescription(string(R.string.media_share))).assertDoesNotExist()
        composeRule.onNode(hasContentDescription(string(R.string.media_save))).assertDoesNotExist()
    }

    @Test
    fun `while Share waits for the file, it says so and both are disabled`() {
        setScreen(MediaPreviewData.sharing)

        val share = composeRule.onNode(hasContentDescription(string(R.string.media_share)))
        share.assertStateDescription(string(R.string.media_share_pending))
        share.assertIsNotEnabled()
        composeRule.onNode(hasContentDescription(string(R.string.media_save))).assertIsNotEnabled()
    }

    @Test
    fun `the reason for the storage permission answers with Continue or Not now`() {
        val rationale =
            MediaPreviewData.withActions.copy(
                actions = MediaActions(canSave = true, showsStorageRationale = true),
            )
        setScreen(rationale)

        composeRule.onNode(hasText(string(R.string.media_storage_rationale_title))).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.media_storage_rationale_continue))).performClick()
        composeRule.onNode(hasText(string(R.string.media_storage_rationale_not_now))).performClick()

        assertEquals(
            listOf(
                MediaViewerEvent.StorageRationaleAnswered(proceed = true),
                MediaViewerEvent.StorageRationaleAnswered(proceed = false),
            ),
            events.filterIsInstance<MediaViewerEvent.StorageRationaleAnswered>(),
        )
    }

    // Delete, More and tooltips

    @Test
    fun `Delete is in More where it is allowed, not in the toolbar, and asks first`() {
        setScreen(MediaPreviewData.allActions)

        composeRule.onNode(hasContentDescription(string(R.string.media_delete))).assertDoesNotExist()
        moreButton().performClick()
        composeRule.onNode(hasText(string(R.string.media_delete))).assertIsDisplayed().performClick()

        assertEquals(MediaViewerEvent.Delete, events.last())
    }

    @Test
    fun `the toolbar is Forward, Share, Save and More, in that order`() {
        setScreen(MediaPreviewData.allActions)

        val lefts =
            listOf(R.string.media_forward, R.string.media_share, R.string.media_save, R.string.media_more).map {
                composeRule
                    .onNode(hasContentDescription(string(it)))
                    .fetchSemanticsNode()
                    .boundsInRoot.left
            }
        assertEquals(lefts.sorted(), lefts)
    }

    @Test
    fun `Forward shows where it is allowed, first, and opens the sheet`() {
        setScreen(MediaPreviewData.allActions)

        composeRule.onNode(hasContentDescription(string(R.string.media_forward))).assertHasClickAction().performClick()

        assertEquals(MediaViewerEvent.Forward, events.last())
        val forward = composeRule.onNode(hasContentDescription(string(R.string.media_forward))).fetchSemanticsNode()
        val share = composeRule.onNode(hasContentDescription(string(R.string.media_share))).fetchSemanticsNode()
        assertTrue(forward.boundsInRoot.left < share.boundsInRoot.left)
    }

    @Test
    fun `Forward is hidden where it is not allowed`() {
        setScreen(MediaPreviewData.withActions)

        composeRule.onNode(hasContentDescription(string(R.string.media_forward))).assertDoesNotExist()
    }

    @Test
    fun `Delete is hidden where it is not allowed`() {
        setScreen(MediaPreviewData.withActions)

        moreButton().performClick()

        composeRule.onNode(hasText(string(R.string.media_show_in_chat))).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.media_delete))).assertDoesNotExist()
    }

    @Test
    fun `the confirmation deletes for everyone only when checked, or cancels`() {
        setScreen(MediaPreviewData.deleteConfirmation)

        composeRule.onNode(hasText(string(R.string.media_delete_photo_title))).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.media_delete_confirm))).performClick()
        composeRule.onNode(hasText(string(R.string.media_delete_for_everyone))).performClick()
        composeRule.onNode(hasText(string(R.string.media_delete_confirm))).performClick()
        composeRule.onNode(hasText(string(R.string.media_delete_cancel))).performClick()

        assertEquals(
            listOf(
                MediaViewerEvent.DeleteConfirmed(forEveryone = false),
                MediaViewerEvent.DeleteConfirmed(forEveryone = true),
                MediaViewerEvent.DeleteDismissed,
            ),
            events.filter { it is MediaViewerEvent.DeleteConfirmed || it == MediaViewerEvent.DeleteDismissed },
        )
    }

    @Test
    fun `More offers Show in chat and Copy, which send their events`() {
        setScreen(MediaPreviewData.withActions)

        moreButton().assertHasClickAction().performClick()
        composeRule.onNode(hasText(string(R.string.media_show_in_chat))).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText(string(R.string.media_show_in_chat))).assertDoesNotExist()
        moreButton().performClick()
        composeRule.onNode(hasText(string(R.string.media_copy))).assertIsDisplayed().performClick()

        assertEquals(listOf(MediaViewerEvent.ShowInChat, MediaViewerEvent.Copy), events.takeLast(2))
    }

    @Test
    fun `where the content may not leave Telegram, More offers only Show in chat`() {
        setScreen(MediaPreviewData.protectedContent)

        moreButton().performClick()

        composeRule.onNode(hasText(string(R.string.media_show_in_chat))).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.media_copy))).assertDoesNotExist()
    }

    @Test
    fun `More offers a video's speed, whose list picks one`() {
        setScreen(MediaPreviewData.video.copy(actions = MediaActions(canSave = true)))

        moreButton().performClick()
        composeRule.onNode(hasText(string(R.string.media_speed))).assertIsDisplayed().performClick()
        composeRule.onNode(hasText("1.5×")).assertIsDisplayed().performClick()

        assertEquals(MediaViewerEvent.SetSpeed(1.5f), events.last())
    }

    @Test
    fun `a photo has no speed`() {
        setScreen(MediaPreviewData.withActions)

        moreButton().performClick()

        composeRule.onNode(hasText(string(R.string.media_speed))).assertDoesNotExist()
    }

    @Test
    fun `the speed chip shows only while the speed is not 1x, and changes it`() {
        setScreen(MediaPreviewData.video)
        composeRule.onNode(hasContentDescription("Playback speed", substring = true)).assertDoesNotExist()

        state = MediaPreviewData.videoFaster
        composeRule.waitForIdle()
        composeRule.onNode(hasContentDescription("Playback speed 1.5×")).assertIsDisplayed().performClick()
        composeRule.onNode(hasText("1×")).performClick()

        assertEquals(MediaViewerEvent.SetSpeed(1f), events.last())
    }

    @Test
    fun `a live photo says so, plays while held and through its actions`() {
        setScreen(MediaPreviewData.livePhoto)
        val page = composeRule.onNode(hasContentDescription(string(R.string.media_live_photo), substring = true))

        page.assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.media_live_badge))).assertDoesNotExist() // Decorative.
        page.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            move()
        }
        composeRule.waitForIdle()
        assertEquals(MediaViewerEvent.HoldLivePhoto(1, held = true), events.last())
        page.performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(MediaViewerEvent.HoldLivePhoto(1, held = false), events.last())
        page.performCustomAction(string(R.string.media_live_play))
        assertEquals(MediaViewerEvent.HoldLivePhoto(1, held = true), events.last())
    }

    @Test
    fun `a video cannot be copied`() {
        setScreen(MediaPreviewData.video.copy(actions = MediaActions(canSave = true)))

        moreButton().performClick()

        composeRule.onNode(hasText(string(R.string.media_show_in_chat))).assertIsDisplayed()
        composeRule.onNode(hasText(string(R.string.media_copy))).assertDoesNotExist()
    }

    @Test
    fun `each toolbar button names itself in a tooltip on a long press`() {
        setScreen(MediaPreviewData.allActions)
        val labels =
            listOf(
                R.string.media_forward,
                R.string.media_share,
                R.string.media_save,
                R.string.media_more,
            )

        labels.map(::string).forEach { label ->
            composeRule.onNode(hasContentDescription(label)).performTouchInput { longClick() }
            composeRule.waitForIdle()

            composeRule.onNode(hasText(label)).assertIsDisplayed()
            // A plain tooltip goes by itself after a while.
            composeRule.mainClock.advanceTimeBy(TOOLTIP_TIMEOUT_MILLIS)
            composeRule.waitForIdle()
            composeRule.onNode(hasText(label)).assertDoesNotExist()
        }
    }

    private fun moreButton(): SemanticsNodeInteraction =
        composeRule.onNode(hasContentDescription(string(R.string.media_more)))

    private fun SemanticsNodeInteraction.performCustomAction(label: String) {
        val action =
            fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        composeRule.runOnUiThread { action.action() }
    }

    private fun SemanticsNodeInteraction.assertStateDescription(expected: String?) {
        assertEquals(expected, fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
    }

    private companion object {
        /** Longer than any double tap timeout, so a single tap counts as one. */
        const val DOUBLE_TAP_TIMEOUT_MILLIS = 1_000L

        /** Longer than a plain tooltip shows. */
        const val TOOLTIP_TIMEOUT_MILLIS = 3_000L

        /** A back gesture halfway across. */
        const val HALF_GESTURE = 0.5f
    }
}
