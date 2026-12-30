package dev.kyralabs.pingogram.feature.media.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.kyralabs.pingogram.core.domain.model.ThemeMode
import dev.kyralabs.pingogram.core.testing.assertAccessible
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImageException
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.media.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** [MediaViewerScreen] with a photo whose file is on the device but can't be decoded. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = COMPACT)
class UnreadablePictureTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule(order = 2)
    val folder = TemporaryFolder()

    private val events = mutableListOf<MediaViewerEvent>()

    private fun show(
        state: MediaViewerUiState,
        error: Throwable = IOException("damaged"),
    ) {
        composeRule.setContent {
            PingogramTheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                DamagedPictures(error) { MediaViewerScreen(state = state, onEvent = { events += it }, onBack = {}) }
            }
        }
        composeRule.waitForIdle()
    }

    private fun string(id: Int): String = RuntimeEnvironment.getApplication().getString(id)

    private fun message() = composeRule.onNodeWithText(string(R.string.media_photo_unreadable))

    private fun openElsewhere() = composeRule.onNodeWithText(string(R.string.media_open_elsewhere))

    private fun page() = composeRule.onNode(hasContentDescription("Photo, 3 of 120, Ada Lovelace", substring = true))

    @Test
    fun `a damaged picture sent as a file says so, and opens in another app`() {
        show(filePictureAt(folder.newFile()))

        message().assertIsDisplayed()
        composeRule.assertAccessible()
        openElsewhere().performClick()

        assertEquals(MediaViewerEvent.OpenElsewhere(messageId = 1), events.last())
    }

    @Test
    fun `a damaged photo says so, with nothing to open elsewhere`() {
        show(photoAt(folder.newFile()))

        message().assertIsDisplayed()
        openElsewhere().assertDoesNotExist()
    }

    @Test
    fun `screen readers hear it as it comes, and from the page`() {
        show(photoAt(folder.newFile()))

        message().assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        page().assert(hasStateDescription(string(R.string.media_photo_unreadable)))
    }

    @Test
    fun `a photo whose file did not come is not called damaged`() {
        show(photoAt(folder.newFile()), TdlibFileImageException(11, "the download stopped"))

        assertNotCalledDamaged()
    }

    @Test
    fun `a photo whose file is gone from the device is not called damaged`() {
        show(photoAt(File(folder.root, "cleared.jpg")))

        assertNotCalledDamaged()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi", fontScale = 2f)
    fun `large text on a phone on its side leaves the message clear of the caption`() {
        show(filePictureAt(folder.newFile()))

        val caption = composeRule.onNode(hasTextStartingWith("The Analytical Engine")).bounds()
        val parts = listOf(message().bounds(), openElsewhere().bounds())
        val screen = composeRule.onNode(isRoot()).bounds()
        parts.forEach { part ->
            assertTrue("$part under the caption at $caption", part.bottom <= caption.top)
            assertTrue("$part outside $screen", part.top >= screen.top)
        }
    }

    private fun assertNotCalledDamaged() {
        message().assertDoesNotExist()
        page().assertIsDisplayed()
        page().assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    private fun SemanticsNodeInteraction.bounds() = fetchSemanticsNode().boundsInRoot

    private fun hasTextStartingWith(start: String) =
        SemanticsMatcher("text starts with \"$start\"") { node ->
            node.config
                .getOrNull(SemanticsProperties.Text)
                .orEmpty()
                .any { it.text.startsWith(start) }
        }
}
