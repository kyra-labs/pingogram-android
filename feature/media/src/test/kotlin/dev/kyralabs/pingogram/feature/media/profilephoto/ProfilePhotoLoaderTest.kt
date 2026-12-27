package dev.kyralabs.pingogram.feature.media.profilephoto

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.UserFullInfo
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhotosPage
import dev.kyralabs.pingogram.core.domain.repository.UserProfileRepository
import dev.kyralabs.pingogram.core.testing.FakeUserProfileRepository
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.page
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.photo
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.photos
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.shown
import dev.kyralabs.pingogram.feature.media.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.ADA
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** When a user's profile photos load, and what the viewer has while they change or fail. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfilePhotoLoaderTest {
    private val profiles = FakeUserProfileRepository()
    private val users = FakeUserRepository()
    private val errors = mutableListOf<DomainError>()

    @BeforeEach
    fun setUp() {
        profiles.photos = photos(25L downTo 1L)
        profileShows(25)
    }

    @Test
    fun `the photo the profile shows is there before anything loads, then the first page comes around it`() =
        runTest {
            val loader = loader(photoId = 25)
            assertEquals(listOf(25L), loader.ids)

            loader.start()
            runCurrent()

            assertEquals((25L downTo 6L).toList(), loader.ids)
        }

    @Test
    fun `a photo further down the list is current once the page that has it is there`() =
        runTest {
            val loader = started(photoId = 3)

            assertEquals(22, loader.pages.value.currentIndex)
            assertEquals((25L downTo 1L).toList(), loader.ids)
        }

    @Test
    fun `more loads as the end comes near, and a page that repeats the last photo adds it once`() =
        runTest {
            val loader = started(photoId = 25)
            settle(loader, 12)
            assertEquals(20, loader.ids.size)

            // Added on another device: the others move down by one, so the next page starts with photo 6 again.
            profiles.photos = listOf(photo(26)) + profiles.photos
            settle(loader, 8)

            assertEquals((25L downTo 1L).toList(), loader.ids)
            assertEquals(8L, loader.current)
        }

    @Test
    fun `a photo deleted meanwhile loads the list again, without a gap, on the photo it was on`() =
        runTest {
            val loader = started(photoId = 25)

            profiles.photos = profiles.photos.filterNot { it.id == 20L }
            settle(loader, 8)

            assertEquals((25L downTo 1L).toList() - 20L, loader.ids)
            assertEquals(8L, loader.current)
        }

    @Test
    fun `the current photo deleted meanwhile gives way to its neighbour`() =
        runTest {
            val loader = started(photoId = 25)

            profiles.photos = profiles.photos.filterNot { it.id == 8L }
            settle(loader, 8)

            assertEquals(7L, loader.current)
            assertFalse(8L in loader.ids)
        }

    @Test
    fun `counts that never agree load the list again once, not for ever`() =
        runTest {
            var asked = 0
            val loader =
                started(photoId = 3) { offset ->
                    asked++
                    page(photos(25L downTo 1L).drop(offset).take(20), total = if (offset == 0) 30 else 25)
                }

            assertEquals(3L, loader.current)
            assertEquals(4, asked)
        }

    @Test
    fun `another photo on the profile loads the list again, and the old one stays until the new one is there`() =
        runTest {
            val answer = CompletableDeferred<Unit>()
            var newer = emptyList<Long>()
            val loader =
                started(photoId = 25) { offset ->
                    if (newer.isNotEmpty()) answer.await()
                    page((newer + (25L downTo 1L)).map { photo(it) }.drop(offset).take(20), total = 25 + newer.size)
                }
            settle(loader, 24)

            newer = listOf(26L)
            profileShows(26)
            runCurrent()
            assertEquals(25L, loader.ids.first())
            answer.complete(Unit)
            runCurrent()

            assertEquals(26L, loader.ids.first())
            assertEquals(24L, loader.current)
        }

    @Test
    fun `the photo a contact has from the user comes in all its sizes once the full info names it`() =
        runTest {
            profileShows(50)
            val loader = started(photoId = 50)
            assertEquals(
                2,
                loader.pages.value.photos
                    .first()
                    .photo.sizes.size,
            )

            profiles.info.emit(Outcome.Success(fullInfo().copy(unlistedPhoto = photo(50))))
            runCurrent()

            assertEquals(
                5,
                loader.pages.value.photos
                    .first()
                    .photo.sizes.size,
            )
            assertEquals(listOf(50L, 25L), loader.ids.take(2))
        }

    @Test
    fun `a failed page is told over the photo that shows, and asked for again with the next page or by hand`() =
        runTest {
            profiles.photosError = DomainError.Network
            val loader = started(photoId = 25)
            assertEquals(listOf(DomainError.Network) to listOf(25L), errors to loader.ids)

            loader.retry()
            runCurrent()
            assertEquals(2, errors.size)

            profiles.photosError = null
            loader.retry()
            runCurrent()
            assertEquals(20, loader.ids.size)

            profiles.photosError = DomainError.Network
            settle(loader, 8)
            assertEquals(3, errors.size)
            profiles.photosError = null
            settle(loader, 7)
            assertEquals(25, loader.ids.size)
        }

    @Test
    fun `where no photo shows yet the failure is the pages' own, until trying again`() =
        runTest {
            profiles.photosError = DomainError.Network
            val loader = started(photoId = 3)
            assertEquals(DomainError.Network, loader.pages.value.error)
            assertTrue(errors.isEmpty())

            profiles.photosError = null
            loader.retry()
            runCurrent()

            assertEquals(3L to null, loader.pages.value.run { currentPhoto?.id to error })
        }

    private fun profileShows(photoId: Long) =
        users.setUsers(MediaFixtures.user(ADA, "Ada", "Lovelace").copy(profilePhoto = shown(photoId)))

    private fun TestScope.loader(
        photoId: Long,
        repository: UserProfileRepository = profiles,
    ) = ProfilePhotoLoader(ADA, photoId, repository, users, backgroundScope, errors::add)

    private fun TestScope.started(
        photoId: Long,
        answers: (suspend (offset: Int) -> UserProfilePhotosPage)? = null,
    ): ProfilePhotoLoader {
        val answering =
            object : UserProfileRepository by profiles {
                override suspend fun profilePhotos(
                    userId: Long,
                    offset: Int,
                    limit: Int,
                ) = if (answers ==
                    null
                ) {
                    profiles.profilePhotos(userId, offset, limit)
                } else {
                    Outcome.Success(answers(offset))
                }
            }
        return loader(photoId, answering).also {
            it.start()
            runCurrent()
        }
    }

    private fun TestScope.settle(
        loader: ProfilePhotoLoader,
        photoId: Long,
    ) {
        loader.onPageSettled(photoId)
        runCurrent()
    }

    private fun fullInfo() =
        UserFullInfo(
            bio = FormattedText.Empty,
            birthdate = null,
            isBlocked = false,
            botDescription = null,
            groupsInCommon = 0,
        )

    private val ProfilePhotoLoader.ids get() = pages.value.photos.map { it.id }
    private val ProfilePhotoLoader.current get() = pages.value.currentPhoto?.id
}
