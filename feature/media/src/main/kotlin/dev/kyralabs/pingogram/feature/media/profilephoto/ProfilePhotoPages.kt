package dev.kyralabs.pingogram.feature.media.profilephoto

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhotosPage
import dev.kyralabs.pingogram.feature.media.ui.MediaCount
import dev.kyralabs.pingogram.feature.media.ui.ProfilePhotoHomes
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * The user's own list of profile photos (`UserProfileRepository.profilePhotos`) as far as it is loaded, from its start:
 * each photo once, though a page repeats some of the one before when photos were added meanwhile. [offset] is how many
 * the pages held, repeated ones too: where the next page starts.
 */
internal data class ListedPhotos(
    val photos: ImmutableList<UserProfilePhoto> = persistentListOf(),
    val totalCount: Int? = null,
    val offset: Int = 0,
    val isComplete: Boolean = false,
) {
    operator fun plus(page: UserProfilePhotosPage): ListedPhotos {
        val known = photos.mapTo(HashSet()) { it.id }
        val added = page.photos.filter { it.photo.sizes.isNotEmpty() && known.add(it.id) }
        val end = offset + page.photos.size
        return ListedPhotos(
            photos = (photos + added).toImmutableList(),
            totalCount = page.totalCount,
            offset = end,
            isComplete = page.photos.isEmpty() || end >= page.totalCount,
        )
    }
}

/**
 * What the viewer of a user's profile photos pages through ([photos]) and which it is on, by its id: the list changes
 * while the viewer is open. [shown] is the photo the user's profile shows, at most 640 px but known before anything
 * loads, [unlisted] the same one in all its sizes where the [listed] ones leave it out, and [error] why loading failed
 * before the current photo was found.
 */
internal data class ProfilePhotoPages(
    val currentId: Long,
    val shown: ProfilePhoto?,
    val unlisted: UserProfilePhoto? = null,
    val listed: ListedPhotos = ListedPhotos(),
    val error: DomainError? = null,
) {
    /** The listed photos, newest first, after the shown one where the list does not have it (yet). */
    val photos: ImmutableList<UserProfilePhoto> = photosWith(shown)

    /** Where the current photo is in [photos]; -1 while it is not loaded. */
    val currentIndex: Int = photos.indexOfFirst { it.id == currentId }

    val currentPhoto: UserProfilePhoto? = photos.getOrNull(currentIndex)

    /** Where each photo goes as the viewer closes. Until the list has loaded, the shown photo may be in it. */
    val homes: ProfilePhotoHomes
        get() =
            ProfilePhotoHomes(
                shown?.id,
                onlyInHeader =
                    listed.offset > 0 && listed.photos.none { it.id == shown?.id },
            )

    /** Whether the next page is due: the current photo is not found yet, or near the end of what is loaded. */
    val needsMore: Boolean
        get() = !listed.isComplete && (currentIndex < 0 || photos.lastIndex - currentIndex < PREFETCH_DISTANCE)

    /** Where [photos] are among all there are, the shown one counted too; null while unknown, and for a single one. */
    val count: MediaCount?
        get() {
            val unlistedCount = photos.size - listed.photos.size
            val total = if (listed.isComplete) photos.size else listed.totalCount?.plus(unlistedCount)
            return total?.coerceAtLeast(photos.size)?.takeIf { it > 1 }?.let { MediaCount(firstNumber = 1, it) }
        }

    /**
     * These pages with the list as [next] has it and [shown] of the same moment. A current photo that is gone gives way
     * to its neighbour, the next older one or else the next newer. Unchanged while the current photo may still come:
     * [next] is a list loaded again that does not reach as far as this one yet.
     */
    fun showing(
        next: ListedPhotos,
        shown: ProfilePhoto?,
    ): ProfilePhotoPages {
        val pages = copy(listed = next, shown = shown, error = null)
        val added = ((next.totalCount ?: 0) - (listed.totalCount ?: 0)).coerceAtLeast(0)
        return when {
            pages.currentIndex >= 0 || currentIndex < 0 -> pages
            next.isComplete || next.photos.size >= listed.photos.size + added -> pages.at(neighbourIn(pages))
            else -> this
        }
    }

    private fun at(photo: UserProfilePhoto?): ProfilePhotoPages = photo?.let { copy(currentId = it.id) } ?: this

    private fun neighbourIn(next: ProfilePhotoPages): UserProfilePhoto? {
        val left = next.photos.mapTo(HashSet()) { it.id }
        val nearest = photos.drop(currentIndex + 1) + photos.take(currentIndex).reversed()
        return nearest.firstOrNull { it.id in left } ?: next.photos.firstOrNull()
    }

    private fun photosWith(shown: ProfilePhoto?): ImmutableList<UserProfilePhoto> =
        when {
            shown == null -> {
                listed.photos
            }

            listed.photos.any { it.id == shown.id } -> {
                listed.photos.map { if (it.id == shown.id) it with shown else it }.toImmutableList()
            }

            else -> {
                val named = unlisted?.takeIf { it.id == shown.id && it.photo.sizes.isNotEmpty() }
                val first = named?.with(shown) ?: UserProfilePhoto(shown.id, shown.asPhoto(), addedDate = 0)
                (listOf(first) + listed.photos).toImmutableList()
            }
        }

    companion object {
        /** How close to the end of what is loaded the current photo comes before the next page loads. */
        const val PREFETCH_DISTANCE = 5
    }
}

/**
 * This photo with the two sizes [shown] has of it too, after its own: what the profile shows is on the device already,
 * and stays in the page while a sharper size loads. The viewer downloads this photo's own files, which it can ask for
 * again; those of [shown] only until the user's photo changes.
 */
private infix fun UserProfilePhoto.with(shown: ProfilePhoto): UserProfilePhoto =
    copy(photo = photo.copy(sizes = (photo.sizes + shown.asPhoto().sizes).toImmutableList()))

private fun ProfilePhoto.asPhoto(): Photo =
    Photo(
        sizes =
            persistentListOf(
                PhotoSize("a", SMALL_SIDE, SMALL_SIDE, small),
                PhotoSize("c", BIG_SIDE, BIG_SIDE, big),
            ),
        minithumbnail = minithumbnail,
    )

/** The sides of a `ProfilePhoto`'s two squares, in pixels. */
private const val SMALL_SIDE = 160
private const val BIG_SIDE = 640
