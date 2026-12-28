package dev.kyralabs.pingogram.feature.media.profilephoto

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onSuccess
import dev.kyralabs.pingogram.core.domain.model.ProfilePhoto
import dev.kyralabs.pingogram.core.domain.repository.UserProfileRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Loads user [userId]'s profile photos for the viewer that opens on [photoId], a page at a time as the current one
 * comes near the end of what is loaded ([pages]). A list that changed loads again from its start, and what was loaded
 * stays meanwhile. A page that fails goes to [onError] if a photo shows, and loads again as the page is turned or with
 * [retry]. Main thread only.
 */
internal class ProfilePhotoLoader(
    private val userId: Long,
    photoId: Long,
    private val profiles: UserProfileRepository,
    private val users: UserRepository,
    private val scope: CoroutineScope,
    private val onError: (DomainError) -> Unit,
) {
    /** The photo the user's profile shows, as last reported: [pages] take it over with the list of the same moment. */
    private var shown: ProfilePhoto? = users.knownUser(userId)?.profilePhoto

    private val _pages = MutableStateFlow(ProfilePhotoPages(photoId, shown))
    val pages: StateFlow<ProfilePhotoPages> = _pages.asStateFlow()

    private var loading: Job? = null

    /** The list changed since it was loaded: it loads again from its start. */
    private var isStale = false

    /** The last page failed: only turning the page, or [retry], loads it again. */
    private var hasFailed = false

    /** Loads the first photos, and follows the user's profile from now on. */
    fun start() {
        scope.launch {
            profiles.fullInfo(userId).collect { info ->
                info.onSuccess { full -> _pages.update { it.copy(unlisted = full.unlistedPhoto) } }
            }
        }
        scope.launch {
            users.profiles
                .map { it[userId]?.profilePhoto }
                .distinctUntilChanged()
                .collect(::onShown)
        }
        load()
    }

    /** The viewer is on photo [photoId] now. */
    fun onPageSettled(photoId: Long) {
        val pages = _pages.value
        if (photoId == pages.currentId || pages.photos.none { it.id == photoId }) return
        _pages.value = pages.copy(currentId = photoId)
        retry()
    }

    /** Loads what failed again, if anything did. */
    fun retry() {
        hasFailed = false
        _pages.update { it.copy(error = null) }
        load()
    }

    /** The user's profile shows [photo]: another one than before means that their photos changed. */
    private fun onShown(photo: ProfilePhoto?) {
        if (photo?.id == shown?.id) return
        shown = photo
        if (_pages.value.shown == null) _pages.update { it.copy(shown = photo) }
        isStale = true
        loading?.cancel()
        retry()
    }

    /**
     * Loads one page after another until the current photo has enough of them after it, from the list's start if it
     * changed. A list that gets shorter as it loads has moved up, and its next page would miss some: it starts again,
     * but only once, so counts that never agree do not load for ever.
     */
    private fun load() {
        if (hasFailed || loading?.isActive == true) return
        loading =
            scope.launch {
                var hasRestarted = isStale
                var listed = if (isStale) ListedPhotos() else _pages.value.listed
                while (listed != _pages.value.listed || _pages.value.needsMore) {
                    when (val page = profiles.profilePhotos(userId, listed.offset)) {
                        is Outcome.Success -> {
                            if (!hasRestarted && page.value.totalCount < (listed.totalCount ?: 0)) {
                                hasRestarted = true
                                isStale = true
                                listed = ListedPhotos()
                            } else {
                                listed += page.value
                                _pages.update { it.showing(listed, shown) }
                            }
                        }

                        is Outcome.Failure -> {
                            return@launch onFailed(page.error)
                        }
                    }
                }
                isStale = false
            }
    }

    private fun onFailed(error: DomainError) {
        hasFailed = true
        if (_pages.value.currentIndex < 0) _pages.update { it.copy(error = error) } else onError(error)
    }
}
