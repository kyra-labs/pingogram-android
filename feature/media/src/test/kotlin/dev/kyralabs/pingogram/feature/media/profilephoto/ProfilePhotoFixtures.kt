package dev.kyralabs.pingogram.feature.media.profilephoto

import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhotosPage
import kotlinx.collections.immutable.toImmutableList

/** Profile photos for tests: photo `7`'s files are 70 (160 px), 71 (640) and 72 (1280), and 78 and 79 its header's. */
internal object ProfilePhotoFixtures {
    const val ADDED = 1_790_000_000L

    fun largestFile(id: Long) = (id * 10 + 2).toInt()

    fun shownFile(id: Long) = (id * 10 + 9).toInt()

    fun photo(
        id: Long,
        vararg sizes: PhotoSize = arrayOf(size(id, 0, 160), size(id, 1, 640), size(id, 2, 1280)),
    ) = UserProfilePhoto(id, Photo(sizes.toList().toImmutableList(), minithumbnail = null), ADDED)

    fun size(
        id: Long,
        file: Int,
        width: Int,
        height: Int = width,
    ) = PhotoSize("x", width, height, FileRef((id * 10 + file).toInt(), 0))

    /** The photo [id] as the user's profile shows it. */
    fun shown(id: Long) =
        ProfilePhoto(
            small = FileRef((id * 10 + 8).toInt(), 0),
            big = FileRef(shownFile(id), 0),
            minithumbnail = null,
            id = id,
        )

    fun photos(ids: LongProgression) = ids.map { photo(it) }

    fun page(
        photos: List<UserProfilePhoto>,
        total: Int,
    ) = UserProfilePhotosPage(photos.toImmutableList(), total)

    fun page(
        ids: LongProgression,
        total: Int,
    ) = page(photos(ids), total)
}
