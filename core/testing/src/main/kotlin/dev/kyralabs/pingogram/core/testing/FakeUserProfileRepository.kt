package dev.kyralabs.pingogram.core.testing

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Birthdate
import dev.kyralabs.pingogram.core.domain.model.UserFullInfo
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhoto
import dev.kyralabs.pingogram.core.domain.model.UserProfilePhotosPage
import dev.kyralabs.pingogram.core.domain.repository.UserProfileRepository
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * A [UserProfileRepository] a test fills: [info] is the full info of whoever is asked for, and [photos] are their
 * profile photos, newest first, which [profilePhotos] pages by offset as TDLib does, or fails with [photosError].
 */
class FakeUserProfileRepository : UserProfileRepository {
    val info = MutableSharedFlow<Outcome<UserFullInfo>>(replay = 1)

    /** The user of every [fullInfo] call. */
    val asked = mutableListOf<Long>()

    var photos: List<UserProfilePhoto> = emptyList()
    var photosError: DomainError? = null

    override fun fullInfo(userId: Long): Flow<Outcome<UserFullInfo>> {
        asked += userId
        return info
    }

    override suspend fun profilePhotos(
        userId: Long,
        offset: Int,
        limit: Int,
    ): Outcome<UserProfilePhotosPage> =
        photosError?.let { Outcome.Failure(it) }
            ?: Outcome.Success(UserProfilePhotosPage(photos.drop(offset).take(limit).toImmutableList(), photos.size))

    override suspend fun setNote(
        userId: Long,
        note: String,
    ): Outcome<Unit> = Outcome.Success(Unit)

    override suspend fun suggestBirthdate(
        userId: Long,
        birthdate: Birthdate,
    ): Outcome<Unit> = Outcome.Success(Unit)
}
