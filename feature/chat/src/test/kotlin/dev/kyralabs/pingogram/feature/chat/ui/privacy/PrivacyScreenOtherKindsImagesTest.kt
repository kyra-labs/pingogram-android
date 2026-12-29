package dev.kyralabs.pingogram.feature.chat.ui.privacy

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.kyralabs.pingogram.core.ui.privacy.LocalPrivacyScreen
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import dev.kyralabs.pingogram.feature.chat.ui.privacy.PrivacyOtherKindsFixtures as Fixtures

/**
 * No picture of a hidden file, round video, giveaway channel or winner is asked for until it is shown
 * (`REQUIREMENTS.md` FR-X25).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
class PrivacyScreenOtherKindsImagesTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val requests = PrivacyImageRequests()
    private val nodes by lazy { PrivacyRowNodes(composeRule) }

    @After
    fun uninstall() = requests.uninstall()

    @Test
    fun `a hidden file's picture thumbnail waits to be shown`() =
        assertWaits(Fixtures.pictureDocument(), listOf(Fixtures.DOCUMENT_THUMBNAIL_FILE))

    @Test
    fun `a hidden round video's still waits to be shown`() =
        assertWaits(Fixtures.videoNote(), listOf(Fixtures.VIDEO_NOTE_STILL_FILE))

    @Test
    fun `a hidden giveaway's channel pictures wait to be shown`() =
        assertWaits(Fixtures.giveaway(withPhotos = true), Fixtures.channelPhotoFiles.take(2))

    @Test
    fun `a hidden winners' pictures wait to be shown`() =
        assertWaits(Fixtures.winners(withPhotos = true), Fixtures.winnerPhotoFiles.toList())

    private fun assertWaits(
        bubble: ChatItem.Bubble,
        files: List<Int>,
    ) {
        requests.install(composeRule.activity)
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalPrivacyScreen provides true) { PrivacyKindsRows(listOf(bubble)) }
            }
        }
        composeRule.waitForIdle()

        assertEquals("asked for while hidden", emptyList<Int>(), requests.fileIds)

        // By screen readers' "Show", which no control under a finger can take.
        nodes.show(nodes.string(R.string.chat_privacy_show))

        assertEquals("asked for once shown", files, requests.fileIds.sorted())
    }
}
