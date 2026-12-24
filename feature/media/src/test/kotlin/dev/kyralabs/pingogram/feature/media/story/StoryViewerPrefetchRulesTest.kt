package dev.kyralabs.pingogram.feature.media.story

import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.AutoDownloadSettings
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.StoryContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The stories viewer and the automatic download rules: the next story's file downloads ahead only where the rules in
 * effect allow its kind and size, while the story on screen downloads under any rules. The viewer opens on Ada's story
 * 11, so story 12 is next, and after it the channel's story 20.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class StoryViewerPrefetchRulesTest : StoryViewerViewModelHarness() {
    private val wifi = AutoDownloadSettings.DefaultWiFiRules

    private fun video(
        storyId: Int,
        size: Long,
    ) = StoryContent.Video(12_000, 720, 1280, false, null, null, FileRef(fileOf(storyId), size))

    private fun setVideo(
        storyId: Int,
        size: Long = 1,
    ) = stories.setStory(photoStory(storyId, ADA).copy(content = video(storyId, size)))

    private fun visible(storyId: Int) = "download:${fileOf(storyId)}:${DownloadPriority.Visible}"

    private fun ahead(storyId: Int) = "download:${fileOf(storyId)}:${DownloadPriority.Prefetch}"

    /** Opens the viewer on story 11, checks its file is asked for, and lets it arrive so the story plays. */
    private fun TestScope.openAndArrive(): StoryViewerViewModel {
        val viewModel = viewModel()
        assertTrue(visible(11) in files.calls, "the story on screen downloads")
        downloaded(11)
        runCurrent()
        return viewModel
    }

    private fun assertNotAhead(storyId: Int) =
        assertFalse(ahead(storyId) in files.calls, "story $storyId must not download ahead: ${files.calls}")

    private fun assertAhead(storyId: Int) =
        assertTrue(ahead(storyId) in files.calls, "story $storyId must download ahead: ${files.calls}")

    @Test
    fun `on Wi-Fi the next photo story downloads ahead`() =
        runViewModelTest {
            autoDownload.value = wifi

            openAndArrive()

            assertAhead(12)
        }

    @Test
    fun `on Wi-Fi the next video story within the size limit downloads ahead`() =
        runViewModelTest {
            autoDownload.value = wifi
            setVideo(12, size = wifi.videoSizeLimit / 2)

            openAndArrive()

            assertAhead(12)
        }

    @Test
    fun `on Wi-Fi a next video story over the size limit does not download ahead`() =
        runViewModelTest {
            autoDownload.value = wifi
            setVideo(12, size = wifi.videoSizeLimit + 1)

            openAndArrive()

            assertNotAhead(12)
        }

    @Test
    fun `on Wi-Fi a next video story exactly at the size limit downloads ahead`() =
        runViewModelTest {
            autoDownload.value = wifi
            setVideo(12, size = wifi.videoSizeLimit)

            openAndArrive()

            assertAhead(12)
        }

    @Test
    fun `on Wi-Fi a next video story of a size not known yet downloads ahead`() =
        runViewModelTest {
            autoDownload.value = wifi
            setVideo(12, size = 0)

            openAndArrive()

            assertAhead(12)
        }

    @Test
    fun `on mobile data a next video story does not download ahead with the default rules`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadSettings.DefaultMobileRules
            setVideo(12)

            openAndArrive()

            assertNotAhead(12)
        }

    @Test
    fun `on mobile data the next photo story downloads ahead while the rules allow photos`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadSettings.DefaultMobileRules

            openAndArrive()

            assertAhead(12)
        }

    @Test
    fun `with Data Saver on or while roaming a next photo story does not download ahead`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing

            openAndArrive()

            assertNotAhead(12)
        }

    @Test
    fun `with Data Saver on or while roaming a next video story does not download ahead`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            setVideo(12)

            openAndArrive()

            assertNotAhead(12)
        }

    @Test
    fun `with photos turned off on Wi-Fi the next photo story does not download ahead`() =
        runViewModelTest {
            autoDownload.value = wifi.copy(photos = false)

            openAndArrive()

            assertNotAhead(12)
        }

    @Test
    fun `with videos turned off on Wi-Fi the next video story does not download ahead`() =
        runViewModelTest {
            autoDownload.value = wifi.copy(videos = false)
            setVideo(12)

            openAndArrive()

            assertNotAhead(12)
        }

    @Test
    fun `the photo story on screen downloads at visible priority under every rule set`() =
        runViewModelTest {
            for (rules in everyRuleSet()) {
                autoDownload.value = rules
                files.calls.clear()

                val viewModel = viewModel()

                assertTrue(visible(11) in files.calls, "$rules: ${files.calls}")
                clear(viewModel)
                runCurrent()
            }
        }

    @Test
    fun `the video story on screen downloads at visible priority under every rule set`() =
        runViewModelTest {
            setVideo(11, size = wifi.videoSizeLimit + 1)
            for (rules in everyRuleSet()) {
                autoDownload.value = rules
                files.calls.clear()

                val viewModel = viewModel()

                assertTrue(visible(11) in files.calls, "$rules: ${files.calls}")
                clear(viewModel)
                runCurrent()
            }
        }

    @Test
    fun `a story that was not downloaded ahead downloads once it shows`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            val viewModel = openAndArrive()
            assertFalse(files.calls.any { it.startsWith("download:${fileOf(12)}:") })

            viewModel.onEvent(StoryViewerEvent.Next)
            runCurrent()

            assertEquals(ADA to 12, viewModel.shownStory)
            assertTrue(visible(12) in files.calls)
        }

    @Test
    fun `the rules in effect when a story shows decide what downloads ahead`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            val viewModel = openAndArrive()
            assertNotAhead(12)

            autoDownload.value = wifi
            viewModel.onEvent(StoryViewerEvent.Next)
            runCurrent()
            downloaded(12)
            runCurrent()

            assertEquals(ADA to 12, viewModel.shownStory)
            assertAhead(20)
        }

    private fun cancel(storyId: Int) = "cancel:${fileOf(storyId)}"

    private fun TestScope.changeRules(rules: AutoDownloadRules) {
        autoDownload.value = rules
        runCurrent()
    }

    private fun assertNothingCancelled() =
        assertFalse(files.calls.any { it.startsWith("cancel:") }, "nothing must be cancelled: ${files.calls}")

    @Test
    fun `a video's download ahead is cancelled when the rules stop allowing it`() =
        runViewModelTest {
            setVideo(12)
            openAndArrive()
            assertAhead(12)
            assertNothingCancelled()

            changeRules(AutoDownloadRules.Nothing)

            assertTrue(cancel(12) in files.calls, "${files.calls}")
        }

    @Test
    fun `a photo's download ahead is cancelled when photos are turned off`() =
        runViewModelTest {
            openAndArrive()
            assertAhead(12)

            changeRules(wifi.copy(photos = false))

            assertTrue(cancel(12) in files.calls, "${files.calls}")
        }

    @Test
    fun `a download ahead stays when the new rules still allow it`() =
        runViewModelTest {
            openAndArrive()
            assertAhead(12)

            changeRules(AutoDownloadSettings.DefaultMobileRules)

            assertNothingCancelled()
        }

    @Test
    fun `a rules change does not cancel the story on screen`() =
        runViewModelTest {
            val viewModel = openAndArrive()
            assertAhead(12)
            viewModel.onEvent(StoryViewerEvent.Next)
            runCurrent()
            assertEquals(ADA to 12, viewModel.shownStory)

            changeRules(AutoDownloadRules.Nothing)

            assertNothingCancelled()
        }

    @Test
    fun `a story whose download ahead was cancelled downloads at visible priority once it shows`() =
        runViewModelTest {
            val viewModel = openAndArrive()
            assertAhead(12)
            changeRules(AutoDownloadRules.Nothing)
            assertTrue(cancel(12) in files.calls, "${files.calls}")

            viewModel.onEvent(StoryViewerEvent.Next)
            runCurrent()

            assertEquals(ADA to 12, viewModel.shownStory)
            assertTrue(visible(12) in files.calls, "${files.calls}")
        }

    @Test
    fun `a rules change cancels nothing while nothing was downloaded ahead`() =
        runViewModelTest {
            autoDownload.value = AutoDownloadRules.Nothing
            openAndArrive()
            assertNotAhead(12)

            changeRules(wifi)
            changeRules(AutoDownloadRules.Nothing)

            assertNothingCancelled()
        }

    @Test
    fun `ahead of a photo story comes its largest size`() {
        val sizes =
            persistentListOf(
                PhotoSize("m", 180, 320, FileRef(1, 1)),
                PhotoSize("y", 1080, 1920, FileRef(2, 1)),
                PhotoSize("x", 450, 800, FileRef(3, 1)),
            )

        assertEquals(2, wifi.fileAhead(StoryContent.Photo(Photo(sizes, null))))
    }

    @Test
    fun `nothing comes ahead of a live or unsupported story`() {
        assertNull(wifi.fileAhead(StoryContent.Live(groupCallId = 77)))
        assertNull(wifi.fileAhead(StoryContent.Unsupported))
    }

    private fun everyRuleSet() =
        listOf(
            AutoDownloadSettings.DefaultWiFiRules,
            AutoDownloadSettings.DefaultMobileRules,
            AutoDownloadRules.Nothing,
        )
}
