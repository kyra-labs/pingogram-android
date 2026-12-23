package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.fullFileId
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.gifContent
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.photoContent
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.videoContent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AutoDownloadNeighbourRulesTest {
    private val limit = 1_000_000L
    private val photosOnly = AutoDownloadRules(photos = true, videoSizeLimit = limit)
    private val videosOnly = AutoDownloadRules(videos = true, videoSizeLimit = limit)

    private fun photo() = requireNotNull(photoContent(1).toViewerMedia())

    private fun video(size: Long): ViewerMedia {
        val content = videoContent(1)
        return ViewerMedia.Clip(content.video.copy(file = FileRef(fullFileId(1), size)))
    }

    private fun gif(size: Long): ViewerMedia {
        val content = gifContent(1)
        return ViewerMedia.Gif(content.animation.copy(file = FileRef(fullFileId(1), size)))
    }

    /** Sizes below, at and above the limit, and unknown, against whether they are within it. */
    private val sizes = listOf(limit - 1 to true, limit to true, limit + 1 to false, 0L to true)

    @Test
    fun `a photo follows the photos rule, whatever the video rules`() {
        assertEquals(true, photosOnly.allows(photo()))
        assertEquals(false, videosOnly.allows(photo()))
        assertEquals(false, AutoDownloadRules.Nothing.allows(photo()))
    }

    @Test
    fun `a video or GIF follows the videos rule and its size limit, an unknown size within it`() {
        for ((size, within) in sizes) {
            for (media in listOf(video(size), gif(size))) {
                assertEquals(within, videosOnly.allows(media), "$size")
                assertEquals(false, photosOnly.allows(media), "$size")
                assertEquals(false, AutoDownloadRules.Nothing.allows(media), "$size")
            }
        }
    }

    @Test
    fun `a page's file is the media's own, prefetched only where allowed`() {
        assertEquals(PageFile(fullFileId(1), mayPrefetch = true), photosOnly.pageFile(photo()))
        assertEquals(PageFile(fullFileId(1), mayPrefetch = false), videosOnly.pageFile(photo()))
    }

    @Test
    fun `an item without media has no file and is not prefetched`() {
        val everything = AutoDownloadRules(photos = true, videos = true, videoSizeLimit = Long.MAX_VALUE)

        assertEquals(PageFile(0, mayPrefetch = false), everything.pageFile(null))
    }
}
