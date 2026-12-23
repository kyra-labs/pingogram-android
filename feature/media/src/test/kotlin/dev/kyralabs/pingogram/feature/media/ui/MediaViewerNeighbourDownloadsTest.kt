package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.AutoDownloadSettings
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.CHAT
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.chat
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.fullFileId
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.gifContent
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.message
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.photoContent
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.smallFileId
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.videoContent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The items next to the shown one download ahead only where the automatic download rules in effect allow their kind
 * and size (`docs/PERFORMANCE.md` §7); the shown one downloads whatever they say.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaViewerNeighbourDownloadsTest : MediaViewerViewModelHarness() {
    private val wifi = AutoDownloadSettings.DefaultWiFiRules
    private val mobile = AutoDownloadSettings.DefaultMobileRules

    private fun video(
        messageId: Long,
        size: Long = SMALL_VIDEO,
    ): MessageContent.Video {
        val content = videoContent(messageId)
        return content.copy(video = content.video.copy(file = FileRef(fullFileId(messageId), size)))
    }

    /** A chat of the items [contents], ids from 1, none of whose files is on the device. */
    private fun serve(vararg contents: MessageContent) {
        media.serve(contents.mapIndexed { index, content -> message(index + 1L, content) })
        for (id in 1L..contents.size) {
            for (fileId in listOf(fullFileId(id), smallFileId(id))) {
                files.setFile(fileId, FileState.NotDownloaded(size = 1_000, canBeDownloaded = true))
            }
        }
    }

    private fun TestScope.changeRules(rules: AutoDownloadRules) {
        files.calls.clear()
        autoDownload.value = rules
        runCurrent()
    }

    private fun visible(id: Long) = "download:${fullFileId(id)}:Visible"

    private fun prefetch(id: Long) = "download:${fullFileId(id)}:Prefetch"

    private fun cancel(id: Long) = "cancel:${fullFileId(id)}"

    @Test
    fun `on Wi-Fi the photo and the small video next to the opened photo download ahead`() =
        runViewModelTest {
            autoDownload.value = wifi
            serve(photoContent(1), photoContent(2), video(3))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2), prefetch(1), prefetch(3)), files.calls)
        }

    @Test
    fun `on mobile data a neighbouring photo downloads ahead, a neighbouring video does not`() =
        runViewModelTest {
            autoDownload.value = mobile
            serve(photoContent(1), photoContent(2), video(3))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2), prefetch(1)), files.calls)
        }

    @Test
    fun `on mobile data a neighbouring GIF does not download ahead`() =
        runViewModelTest {
            autoDownload.value = mobile
            serve(gifContent(1), photoContent(2), photoContent(3))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2), prefetch(3)), files.calls)
        }

    @Test
    fun `with Data Saver or roaming no neighbour downloads, only the opened photo`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            serve(photoContent(1), photoContent(2), video(3))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2)), files.calls)
        }

    @Test
    fun `with Data Saver or roaming the opened large video still downloads`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            serve(photoContent(1), video(2, size = LARGE_VIDEO), gifContent(3))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2)), files.calls)
        }

    @Test
    fun `on Wi-Fi a neighbouring video over the size limit does not download, one at the limit does`() =
        runViewModelTest {
            autoDownload.value = wifi
            serve(video(1, size = wifi.videoSizeLimit + 1), photoContent(2), video(3, size = wifi.videoSizeLimit))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2), prefetch(3)), files.calls)
        }

    @Test
    fun `a neighbouring video of unknown size counts as within the limit`() =
        runViewModelTest {
            autoDownload.value = wifi
            serve(video(1, size = 0), photoContent(2))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2), prefetch(1)), files.calls)
        }

    @Test
    fun `turning to a neighbour that was not downloaded downloads it`() =
        runViewModelTest {
            autoDownload.value = mobile
            serve(photoContent(1), photoContent(2), video(3, size = LARGE_VIDEO))
            val viewModel = viewModel(messageId = 2)
            files.calls.clear()

            send(viewModel, MediaViewerEvent.PageSettled(3))

            assertEquals(visible(3), files.calls.first())
        }

    @Test
    fun `leaving Wi-Fi cancels the neighbouring video's download, not the photo's or the shown item's`() =
        runViewModelTest {
            autoDownload.value = wifi
            serve(photoContent(1), photoContent(2), video(3))
            viewModel(messageId = 2)

            changeRules(mobile)

            assertEquals(listOf(cancel(3)), files.calls)
        }

    @Test
    fun `leaving Wi-Fi leaves the file of an item that was shown, and does not ask for it again`() =
        runViewModelTest {
            autoDownload.value = wifi
            serve(photoContent(1), video(2), photoContent(3))
            val viewModel = viewModel(messageId = 2)
            send(viewModel, MediaViewerEvent.PageSettled(3))

            changeRules(mobile)

            assertEquals(emptyList<String>(), files.calls)
        }

    @Test
    fun `getting back to Wi-Fi downloads the neighbouring video ahead`() =
        runViewModelTest {
            autoDownload.value = mobile
            serve(photoContent(1), photoContent(2), video(3))
            viewModel(messageId = 2)

            changeRules(wifi)

            assertEquals(listOf(prefetch(3)), files.calls)
        }

    @Test
    fun `a file the user saved is not cancelled by a network change`() =
        runViewModelTest {
            autoDownload.value = wifi
            // Save is offered only in a chat known to let its content leave.
            chats.chats.value = mapOf(CHAT to chat(CHAT, "Engines"))
            serve(photoContent(1), video(2), photoContent(3))
            val viewModel = viewModel(messageId = 2)
            send(viewModel, MediaViewerEvent.Save)
            assertEquals(1, files.calls.count { it == "downloadFromMessage:${fullFileId(2)}:2" })
            send(viewModel, MediaViewerEvent.PageSettled(3))

            changeRules(AutoDownloadRules.Nothing)

            // Only the neighbour that was never shown stops: the saved video's download stays the user's.
            assertEquals(listOf(cancel(1)), files.calls)
            // Back on Wi-Fi it is a neighbour that may download, but is not asked for again as one.
            changeRules(wifi)
            assertEquals(emptyList<String>(), files.calls)
        }

    @Test
    fun `a live photo's motion downloads under rules that download nothing`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            val motion = video(2).video.copy(file = FileRef(MOTION_FILE, 2_000_000))
            serve(photoContent(1), photoContent(2).copy(motion = motion))
            files.setFile(MOTION_FILE, FileState.NotDownloaded(size = 1_000, canBeDownloaded = true))

            viewModel(messageId = 2)

            assertEquals(listOf(visible(2), "download:$MOTION_FILE:Prefetch"), files.calls)
        }

    private companion object {
        const val SMALL_VIDEO = 8_000_000L
        const val LARGE_VIDEO = 200_000_000L
        const val MOTION_FILE = 991
    }
}
