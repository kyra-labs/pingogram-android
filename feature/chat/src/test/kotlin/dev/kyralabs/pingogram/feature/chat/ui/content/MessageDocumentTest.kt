package dev.kyralabs.pingogram.feature.chat.ui.content

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage
import dev.kyralabs.pingogram.core.ui.theme.PingogramTheme
import dev.kyralabs.pingogram.feature.chat.ui.COMPACT
import dev.kyralabs.pingogram.feature.chat.ui.ComponentActivityRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A document's download: pausing it, and a paused one saying so and going on where it stopped when tapped (TDLib keeps
 * what came), rather than looking like one under way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = COMPACT)
@OptIn(ExperimentalCoilApi::class)
class MessageDocumentTest {
    @get:Rule(order = 0)
    val componentActivity = ComponentActivityRegistration()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var downloads = 0
    private var pauses = 0

    @Test
    fun `a download under way pauses`() {
        setDocument(isActive = true)

        composeRule.onNodeWithContentDescription("Pause download").performClick()

        assertEquals(1, pauses)
        assertEquals(0, downloads)
    }

    @Test
    fun `a paused download says so and resumes`() {
        setDocument(isActive = false)

        composeRule.onNodeWithText("Paused", substring = true).assertExists()
        composeRule.onNodeWithContentDescription("Resume download").performClick()

        assertEquals(1, downloads)
        assertEquals(0, pauses)
    }

    @Test
    fun `a picture file with a thumbnail asks for the thumbnail`() {
        val asked = askedImages(ContentPreviewData.imageDocument)

        assertEquals(
            listOf(
                ContentPreviewData.imageDocument.document.thumbnail
                    ?.file
                    ?.id,
            ),
            asked,
        )
    }

    @Test
    fun `a picture file without a thumbnail shows its icon and asks for no image`() {
        val asked = askedImages(ContentPreviewData.document("long.png", "image/png"))

        assertEquals(emptyList<Int>(), asked)
        composeRule.onNodeWithText("long.png", substring = true).assertExists()
    }

    @Test
    fun `a picture file without a thumbnail has its icon before its name, as any other file has`() {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                Column {
                    listOf("report.pdf" to "application/pdf", "long.png" to "image/png").forEach { (name, type) ->
                        MessageDocument(
                            content = ContentPreviewData.document(name, type),
                            fileState = FileState.Downloaded(path = "", size = SIZE),
                            onDownload = {},
                            onCancel = {},
                            onOpen = {},
                        )
                    }
                }
            }
        }

        val other =
            composeRule
                .onNodeWithText(
                    "report.pdf",
                    substring = true,
                    useUnmergedTree = true,
                ).getUnclippedBoundsInRoot()
                .left
        val picture =
            composeRule
                .onNodeWithText(
                    "long.png",
                    substring = true,
                    useUnmergedTree = true,
                ).getUnclippedBoundsInRoot()
                .left
        assertTrue("no icon before the other file's name", other > 0.dp)
        assertEquals(other, picture)
    }

    /** The files [content]'s downloaded file row asks the image loader for. */
    private fun askedImages(content: MessageContent.Document): List<Int> {
        val asked = mutableListOf<Int>()
        val handler =
            AsyncImagePreviewHandler { request ->
                (request.data as? TdlibFileImage)?.let { asked += it.fileId }
                createBitmap(1, 1).asImage()
            }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalAsyncImagePreviewHandler provides handler,
            ) {
                PingogramTheme(dynamicColor = false) {
                    MessageDocument(
                        content = content,
                        fileState = FileState.Downloaded(path = "", size = SIZE),
                        onDownload = {},
                        onCancel = {},
                        onOpen = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        return asked.distinct()
    }

    private fun setDocument(isActive: Boolean) {
        composeRule.setContent {
            PingogramTheme(dynamicColor = false) {
                MessageDocument(
                    content = ContentPreviewData.document("report.pdf", "application/pdf"),
                    fileState = FileState.Downloading(downloadedSize = HALF, size = SIZE, isActive = isActive),
                    onDownload = { downloads++ },
                    onCancel = { pauses++ },
                    onOpen = {},
                )
            }
        }
    }

    private companion object {
        const val SIZE = 4_000_000L
        const val HALF = SIZE / 2
    }
}
