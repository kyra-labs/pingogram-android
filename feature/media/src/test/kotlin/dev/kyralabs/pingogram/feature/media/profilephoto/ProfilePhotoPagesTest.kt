package dev.kyralabs.pingogram.feature.media.profilephoto

import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.largestFile
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.page
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.photo
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.shown
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.shownFile
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.size
import dev.kyralabs.pingogram.feature.media.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.media.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures
import dev.kyralabs.pingogram.feature.media.ui.MediaItemMapper
import dev.kyralabs.pingogram.feature.media.ui.ProfilePhotoHomes
import dev.kyralabs.pingogram.feature.media.ui.toViewerMedia
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Locale

/** Which photos the viewer of a user's profile photos has, in which files, and which it is on, as the list changes. */
class ProfilePhotoPagesTest {
    @Test
    fun `before the list loads there is the profile's own photo, at the size the profile has`() {
        val pages = pagesOn(9, shown(9))

        assertEquals(listOf(9L) to 0, pages.ids to pages.currentIndex)
        assertEquals(
            shownFile(9),
            pages.photos
                .single()
                .toViewerMedia()
                .fileId,
        )
        assertNull(pages.count)
        assertTrue(pages.needsMore)
    }

    @Test
    fun `once the list has it, it keeps its page and takes the list's files, the profile's own beside them`() {
        val pages = pagesOn(9, shown(9)).showing(ListedPhotos() + page(9L downTo 7L, total = 3), shown(9))

        assertEquals(listOf(9L, 8L, 7L) to 0, pages.ids to pages.currentIndex)
        val media = pages.photos.first().toViewerMedia()
        assertEquals(largestFile(9), media.fileId)
        assertTrue(shownFile(9) in media.photo.sizes.map { it.file.id })
        assertEquals(1 to 3, pages.count?.run { firstNumber to total })
    }

    @Test
    fun `of two files of the same size the list's is the one to download`() {
        val small = page(listOf(photo(9, size(9, 1, 640))), total = 1)

        val pages = pagesOn(9, shown(9)).showing(ListedPhotos() + small, shown(9))

        assertEquals(
            91,
            pages.photos
                .single()
                .toViewerMedia()
                .fileId,
        )
    }

    @Test
    fun `a photo the list leaves out comes first, counted too, in all its sizes once they are known`() {
        val pages = pagesOn(50, shown(50)).showing(ListedPhotos() + page(9L downTo 7L, total = 12), shown(50))

        assertEquals(listOf(50L, 9L, 8L, 7L), pages.ids)
        assertEquals(13, pages.count?.total)
        assertEquals(
            shownFile(50),
            pages.photos
                .first()
                .toViewerMedia()
                .fileId,
        )
        val named = pages.copy(unlisted = photo(50))
        assertEquals(pages.ids, named.ids)
        assertEquals(
            largestFile(50),
            named.photos
                .first()
                .toViewerMedia()
                .fileId,
        )
        assertEquals(pages.photos.first(), pages.copy(unlisted = photo(51)).photos.first(), "another photo's sizes")
    }

    @Test
    fun `the header's photo is known to have no place in the carousel once the list has loaded without it`() {
        assertEquals(ProfilePhotoHomes(9), pagesOn(9, shown(9)).homes)

        val listed = ListedPhotos() + page(9L downTo 7L, total = 3)
        assertEquals(ProfilePhotoHomes(9), pagesOn(9, shown(9)).showing(listed, shown(9)).homes)
        assertEquals(ProfilePhotoHomes(50, onlyInHeader = true), pagesOn(9, shown(50)).showing(listed, shown(50)).homes)
    }

    @Test
    fun `a page that repeats the last photo of the one before adds it once, and the next page starts after it`() {
        val listed = ListedPhotos() + page(9L downTo 7L, total = 6) + page(7L downTo 5L, total = 7)

        assertEquals(listOf(9L, 8L, 7L, 6L, 5L), listed.photos.map { it.id })
        assertEquals(6, listed.offset)
        assertFalse(listed.isComplete)
        assertTrue((listed + page(4L..4L, total = 7)).isComplete)
    }

    @Test
    fun `an empty page ends the list, whatever the count says, and the count is then what is there`() {
        val listed = ListedPhotos() + page(9L downTo 7L, total = 5) + page(1L..0L, total = 5)

        val pages = pagesOn(9, shown(9)).showing(listed, shown(9))

        assertFalse(pages.needsMore)
        assertEquals(3, pages.count?.total)
    }

    @Test
    fun `a photo without sizes is left out, and a single photo has no position`() {
        val listed = page(listOf(photo(9), photo(8, sizes = emptyArray())), total = 2)

        val pages = pagesOn(9, shown(9)).showing(ListedPhotos() + listed, shown(9))

        assertEquals(listOf(9L), pages.ids)
        assertNull(pages.count)
    }

    @Test
    fun `more is due near the end of what is loaded only`() {
        val listed = ListedPhotos() + page(30L downTo 11L, total = 30)

        assertFalse(pagesOn(30, shown(30)).showing(listed, shown(30)).needsMore)
        assertTrue(pagesOn(14, shown(30)).showing(listed, shown(30)).needsMore)
        assertTrue(pagesOn(3, shown(30)).showing(listed, shown(30)).needsMore, "it is still to be found")
    }

    @Test
    fun `when the current photo is deleted the next older one is current, or the newer one after the last`() {
        val before = pagesOn(8, shown(9)).showing(ListedPhotos() + page(9L downTo 7L, total = 3), shown(9))

        assertEquals(7L, before.showing(ListedPhotos() + page(9L downTo 7L step 2, total = 2), shown(9)).currentId)
        assertEquals(9L, before.showing(ListedPhotos() + page(9L..9L, total = 1), shown(9)).currentId)
        assertEquals(-1, before.showing(ListedPhotos() + page(1L..0L, total = 0), null).currentIndex)
    }

    @Test
    fun `a list loaded again takes the old one's place once it has the current photo or reaches as far`() {
        val before = pagesOn(5, shown(9)).showing(ListedPhotos() + page(9L downTo 4L, total = 6), shown(9))
        val start = ListedPhotos() + page(10L downTo 8L, total = 6)

        assertSame(before, before.showing(start, shown(10)))
        assertEquals(5L, before.showing(start + page(7L downTo 5L, total = 6), shown(10)).currentId)
        val without = start + page(7L downTo 6L, total = 6) + page(4L..4L, total = 6)
        assertEquals(4L, before.showing(without, shown(10)).currentId)
    }

    @Test
    fun `a photo shows in its square crop, and whole where Telegram has no square of it`() {
        val wide = size(9, 3, width = 1280, height = 960)

        assertEquals(91, photo(9, size(9, 0, 160), size(9, 1, 640), wide).toViewerMedia().fileId)
        assertEquals(93, photo(9, wide).toViewerMedia().fileId)
    }

    @Test
    fun `an item names the user and the day it was added, and no day while that is not known`() {
        val mapper = MediaItemMapper(FakeWallClock(MediaFixtures.NOW), FakeTimePatterns()) { Locale.US }
        val photos = pagesOn(50, shown(50)).showing(ListedPhotos() + page(9L..9L, total = 1), shown(50)).photos

        val items = mapper.map(photos, UiText.Plain("Ada Lovelace"))

        assertEquals(listOf(50L to "", 9L to "Sep 21, 2:13 PM"), items.map { it.messageId to it.date })
        assertTrue(items.all { it.sender == UiText.Plain("Ada Lovelace") && it.caption.text.isEmpty() && !it.isHidden })
    }

    private fun pagesOn(
        id: Long,
        shown: ProfilePhoto?,
    ) = ProfilePhotoPages(currentId = id, shown = shown)

    private val ProfilePhotoPages.ids get() = photos.map { it.id }
}
