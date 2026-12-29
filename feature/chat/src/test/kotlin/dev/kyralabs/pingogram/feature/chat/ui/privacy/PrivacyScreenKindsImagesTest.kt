package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyKindsFixtures as Fixtures

/**
 * Nothing of a hidden rich message's or poll's pictures is asked for until a tap shows it (`REQUIREMENTS.md` FR-X25).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenKindsImagesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val requests = PrivacyImageRequests()

    @After
    fun uninstall() = requests.uninstall()

    @Test
    fun `a hidden rich message's photo waits to be shown`() =
        assertWaits(Fixtures.rich(), Fixtures.photoFiles(Fixtures.RICH_PHOTO_FILE))

    @Test
    fun `a hidden rich message's video still waits to be shown`() =
        assertWaits(Fixtures.rich(Fixtures.richVideo()), only(Fixtures.RICH_VIDEO_STILL))

    @Test
    fun `a hidden rich message's GIF still waits to be shown`() =
        assertWaits(Fixtures.rich(Fixtures.richGif()), only(Fixtures.GIF_STILL))

    @Test
    fun `a hidden poll's photo waits to be shown`() =
        assertWaits(Fixtures.poll(), Fixtures.photoFiles(Fixtures.POLL_PHOTO_FILE))

    @Test
    fun `a hidden poll's video still waits to be shown`() =
        assertWaits(Fixtures.poll(Fixtures.pollVideo()), only(Fixtures.POLL_VIDEO_STILL))

    @Test
    fun `off, a rich message's photo is asked for at once`() =
        assertAsksAtOnce(Fixtures.rich(), Fixtures.photoFiles(Fixtures.RICH_PHOTO_FILE))

    @Test
    fun `off, a rich message's video still is asked for at once`() =
        assertAsksAtOnce(Fixtures.rich(Fixtures.richVideo()), only(Fixtures.RICH_VIDEO_STILL))

    @Test
    fun `off, a rich message's GIF still is asked for at once`() =
        assertAsksAtOnce(Fixtures.rich(Fixtures.richGif()), only(Fixtures.GIF_STILL))

    @Test
    fun `off, a poll's photo is asked for at once`() =
        assertAsksAtOnce(Fixtures.poll(), Fixtures.photoFiles(Fixtures.POLL_PHOTO_FILE))

    @Test
    fun `off, a poll's video still is asked for at once`() =
        assertAsksAtOnce(Fixtures.poll(Fixtures.pollVideo()), only(Fixtures.POLL_VIDEO_STILL))

    /** A file id of its own, as the range of files a picture may ask for. */
    private fun only(fileId: Int) = fileId..fileId

    private fun show(
        bubble: ChatItem.Bubble,
        privacyScreen: Boolean,
    ) {
        requests.install(composeRule.activity)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides privacyScreen) {
                    PrivacyKindsRows(listOf(bubble))
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun assertWaits(
        bubble: ChatItem.Bubble,
        files: IntRange,
    ) {
        show(bubble, privacyScreen = true)

        assertEquals("asked for while hidden", emptyList<Int>(), requests.fileIds)

        composeRule.onNodeWithTag(PRIVACY_ROW_TAG).performTouchInput { click() }
        composeRule.waitForIdle()

        assertRequested(files)
    }

    private fun assertAsksAtOnce(
        bubble: ChatItem.Bubble,
        files: IntRange,
    ) {
        show(bubble, privacyScreen = false)

        assertRequested(files)
    }

    private fun assertRequested(files: IntRange) =
        assertTrue(
            "expected one of $files once shown, asked for ${requests.fileIds}",
            requests.fileIds.isNotEmpty() && requests.fileIds.all { it in files },
        )
}
