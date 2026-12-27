package dev.kyralabs.pingogram.feature.media.profilephoto

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.repository.AutoDownloadPolicy
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedStorageRepository
import dev.kyralabs.pingogram.core.domain.repository.UserProfileRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.navigation.ProfilePhotoViewerRoute
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.fullName
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.media.ui.MediaActions
import dev.kyralabs.pingogram.feature.media.ui.MediaDownloads
import dev.kyralabs.pingogram.feature.media.ui.MediaItemMapper
import dev.kyralabs.pingogram.feature.media.ui.MediaSharing
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEffect
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEvent
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState
import dev.kyralabs.pingogram.feature.media.ui.followedFileIds
import dev.kyralabs.pingogram.feature.media.ui.mediaAction
import dev.kyralabs.pingogram.feature.media.ui.pageFile
import dev.kyralabs.pingogram.feature.media.ui.progressOf
import dev.kyralabs.pingogram.feature.media.ui.showError
import dev.kyralabs.pingogram.feature.media.ui.statesOf
import dev.kyralabs.pingogram.feature.media.ui.toViewerMedia
import dev.kyralabs.pingogram.feature.media.ui.withoutProgress
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

/**
 * A user's profile photos in the media viewer (`REQUIREMENTS.md` FR-P2), from the one the route opens it on, as the
 * viewer's own [uiState], events and effects. Downloads, Share and Save are the media viewer's; a user whose chat
 * protects its content has neither Share nor Save. It takes one repository per kind of data, plus what tests replace,
 * hence `LongParameterList` is suppressed.
 */
@Suppress("LongParameterList")
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProfilePhotoViewerViewModel internal constructor(
    route: ProfilePhotoViewerRoute,
    savedStateHandle: SavedStateHandle,
    profileRepository: UserProfileRepository,
    userRepository: UserRepository,
    chatRepository: ChatRepository,
    fileRepository: FileRepository,
    sharedStorage: SharedStorageRepository,
    autoDownload: Flow<AutoDownloadRules>,
    private val mapper: MediaItemMapper,
    dispatcher: CoroutineDispatcher,
    applicationScope: CoroutineScope,
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        profileRepository: UserProfileRepository,
        userRepository: UserRepository,
        chatRepository: ChatRepository,
        fileRepository: FileRepository,
        sharedStorage: SharedStorageRepository,
        autoDownload: AutoDownloadPolicy,
        clock: WallClock,
        timePatterns: TimePatterns,
        @Dispatcher(Default) dispatcher: CoroutineDispatcher,
        @ApplicationScope applicationScope: CoroutineScope,
    ) : this(
        savedStateHandle.toRoute<ProfilePhotoViewerRoute>(),
        savedStateHandle,
        profileRepository,
        userRepository,
        chatRepository,
        fileRepository,
        sharedStorage,
        autoDownload.rules,
        MediaItemMapper(clock, timePatterns, Locale::getDefault),
        dispatcher,
        applicationScope,
    )

    private val effectChannel = Channel<MediaViewerEffect>(Channel.BUFFERED)

    /** One-off effects for the screen: snackbars, and the file to share. */
    val effects: Flow<MediaViewerEffect> = effectChannel.receiveAsFlow()

    private val loader =
        ProfilePhotoLoader(
            userId = route.userId,
            photoId = savedStateHandle[KEY_CURRENT] ?: route.photoId,
            profiles = profileRepository,
            users = userRepository,
            scope = viewModelScope,
            onError = effectChannel::showError,
        )

    private val sharing =
        MediaSharing(
            canBeSaved = { Outcome.Success(true) },
            isProtected = chatRepository.chat(route.userId).map { it?.hasProtectedContent == true },
            sharedStorage = sharedStorage,
            savedStateHandle = savedStateHandle,
            scope = viewModelScope,
            effects = effectChannel,
        )

    private val downloads =
        MediaDownloads(fileRepository, viewModelScope) { error ->
            sharing.onDownloadFailed()
            effectChannel.showError(error)
        }

    private var knownFiles: Map<Int, FileState> = emptyMap()

    /** The states of the files of the current photo and its neighbours. */
    private val files: StateFlow<ImmutableMap<Int, FileState>> =
        loader.pages
            .map { it.nearbyFileIds() }
            .distinctUntilChanged()
            .flatMapLatest { ids -> fileRepository.statesOf(ids, knownFiles) }
            .onEach { knownFiles = it }
            .stateIn(viewModelScope, SharingStarted.Eagerly, persistentMapOf())

    /** The download progress of [files], by file id: kept out of [uiState], as the media viewer's is. */
    val downloadProgress: StateFlow<ImmutableMap<Int, Float>> =
        files
            .map(::progressOf)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), persistentMapOf())

    private val name: Flow<UiText> =
        userRepository.profiles.map { nameOf(it[route.userId]) }.distinctUntilChanged()

    val uiState: StateFlow<MediaViewerUiState> =
        combine(
            combine(loader.pages, name, ::stateOf).flowOn(dispatcher),
            files.map(::withoutProgress).distinctUntilChanged(),
            sharing.state(loader.pages.map { it.currentPhoto?.id }.distinctUntilChanged()),
            ::withFiles,
        ).stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            stateOf(loader.pages.value, nameOf(userRepository.knownUser(route.userId))),
        )

    init {
        addCloseable { downloads.cancelAll(files.value, applicationScope) }
        viewModelScope.launch {
            combine(loader.pages, files, autoDownload) { pages, files, rules ->
                downloads.focus(pages.photos.map { rules.pageFile(it.toViewerMedia()) }, pages.currentIndex, files)
                val target = pages.currentPhoto?.let { MediaSharing.Target(it.id, it.toViewerMedia()) }
                sharing.focus(target, files)
            }.collect {}
        }
        viewModelScope.launch {
            loader.pages
                .map { it.currentId }
                .distinctUntilChanged()
                .collect { savedStateHandle[KEY_CURRENT] = it }
        }
        loader.start()
    }

    fun onEvent(event: MediaViewerEvent) {
        when (event) {
            is MediaViewerEvent.PageSettled -> loader.onPageSettled(event.messageId)

            MediaViewerEvent.Retry -> retry()

            MediaViewerEvent.Share, MediaViewerEvent.Save -> event.mediaAction?.let(sharing::start)

            is MediaViewerEvent.StoragePermissionChecked -> sharing.permission.onChecked(event.showRationale)

            is MediaViewerEvent.StorageRationaleAnswered -> sharing.permission.onRationaleAnswered(event.proceed)

            is MediaViewerEvent.StoragePermissionResult -> sharing.permission.onResult(event.granted)

            // The rest is about videos and messages, and a profile photo is neither.
            else -> Unit
        }
    }

    private fun retry() {
        loader.pages.value.currentPhoto
            ?.let { downloads.retry(it.toViewerMedia().fileId, files.value) }
        loader.retry()
    }

    private fun stateOf(
        pages: ProfilePhotoPages,
        name: UiText,
    ): MediaViewerUiState =
        when {
            pages.currentIndex >= 0 -> {
                val items = mapper.map(pages.photos, name)
                MediaViewerUiState.Content(items, pages.currentIndex, pages.count, homes = pages.homes)
            }

            pages.error != null -> {
                MediaViewerUiState.Error(pages.error)
            }

            else -> {
                if (pages.listed.isComplete) MediaViewerUiState.Unavailable else MediaViewerUiState.Loading
            }
        }

    internal companion object {
        /** The current photo's id, which survives process death. */
        const val KEY_CURRENT = "profilePhotos.current"

        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** The full name of [user], or "Someone" while TDLib has not told. */
private fun nameOf(user: User?): UiText = user?.fullName() ?: UiText.resource(R.string.preview_someone)

/** The files of the current photo and its neighbours, in every size: the page shows the largest one on the device. */
private fun ProfilePhotoPages.nearbyFileIds(): Set<Int> =
    if (currentIndex < 0) {
        emptySet()
    } else {
        (currentIndex - 1..currentIndex + 1)
            .mapNotNull(photos::getOrNull)
            .flatMapTo(LinkedHashSet()) { it.toViewerMedia().followedFileIds }
    }

private fun withFiles(
    state: MediaViewerUiState,
    files: ImmutableMap<Int, FileState>,
    actions: MediaActions,
): MediaViewerUiState = if (state is MediaViewerUiState.Content) state.copy(files = files, actions = actions) else state
