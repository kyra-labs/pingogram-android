package dev.kyralabs.pingogram.feature.media.profilephoto

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.AutoDownloadRules
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.navigation.ProfilePhotoViewerRoute
import dev.kyralabs.pingogram.core.testing.FakeUserProfileRepository
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.largestFile
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.photos
import dev.kyralabs.pingogram.feature.media.profilephoto.ProfilePhotoFixtures.shown
import dev.kyralabs.pingogram.feature.media.ui.FakeChatRepository
import dev.kyralabs.pingogram.feature.media.ui.FakeFileRepository
import dev.kyralabs.pingogram.feature.media.ui.FakeSharedStorageRepository
import dev.kyralabs.pingogram.feature.media.ui.FakeTimePatterns
import dev.kyralabs.pingogram.feature.media.ui.FakeUserRepository
import dev.kyralabs.pingogram.feature.media.ui.FakeWallClock
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures
import dev.kyralabs.pingogram.feature.media.ui.MediaFixtures.ADA
import dev.kyralabs.pingogram.feature.media.ui.MediaItemMapper
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEffect
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEvent
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilePhotoViewerViewModelTest {
    private val profiles = FakeUserProfileRepository()
    private val users = FakeUserRepository()
    private val chats = FakeChatRepository()
    private val files = FakeFileRepository()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        users.setUsers(MediaFixtures.user(ADA, "Ada", "Lovelace").copy(profilePhoto = shown(25)))
        profiles.photos = photos(25L downTo 1L)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the photo the profile shows has its page at once, then its place among them all`() =
        runTest {
            val viewModel = create(photoId = 25)
            assertEquals(listOf(25L) to null, viewModel.content.run { items.map { it.messageId } to count })
            assertEquals(UiText.Plain("Ada Lovelace"), viewModel.content.current.sender)

            collect(viewModel)

            assertEquals(1 to 25, viewModel.position)
            assertEquals("Sep 21, 2:13 PM", viewModel.content.current.date)
        }

    @Test
    fun `another photo loads first, and shows at its place`() =
        runTest {
            val viewModel = create(photoId = 3)
            assertEquals(MediaViewerUiState.Loading, viewModel.uiState.value)

            collect(viewModel)

            assertEquals(3L, viewModel.content.current.messageId)
            assertEquals(23 to 25, viewModel.position)
        }

    @Test
    fun `another photo that cannot load is an error to try again, and one that is gone is not`() =
        runTest {
            profiles.photosError = DomainError.Network
            val viewModel = opened(photoId = 3)
            assertEquals(MediaViewerUiState.Error(DomainError.Network), viewModel.uiState.value)

            profiles.photosError = null
            send(viewModel, MediaViewerEvent.Retry)

            assertEquals(3L, viewModel.content.current.messageId)
            assertEquals(MediaViewerUiState.Unavailable, opened(photoId = 99).uiState.value)
        }

    @Test
    fun `a failure while a photo shows is a snackbar`() =
        runTest {
            profiles.photosError = DomainError.Network

            opened(photoId = 25).effects.test {
                assertEquals(MediaViewerEffect.ShowError(DomainError.Network), awaitItem())
            }
        }

    @Test
    fun `after process death it opens on the photo it was on`() =
        runTest {
            val handle = SavedStateHandle()
            send(opened(photoId = 25, handle), MediaViewerEvent.PageSettled(22))

            assertEquals(22L, opened(photoId = 25, handle).content.current.messageId)
        }

    @Test
    fun `the current photo downloads at once and its neighbour ahead, and a failed one again when tried again`() =
        runTest {
            val missing = FileState.NotDownloaded(size = 1, canBeDownloaded = true)
            files.setFile(largestFile(25), missing)
            files.setFile(largestFile(24), missing)
            files.onDownload = { Outcome.Failure(DomainError.Network) }
            val viewModel = opened(photoId = 25)
            assertEquals(1, files.calls.count { it == "download:${largestFile(25)}:Visible" })
            assertTrue("download:${largestFile(24)}:Prefetch" in files.calls)

            send(viewModel, MediaViewerEvent.Retry)
            assertEquals(2, files.calls.count { it == "download:${largestFile(25)}:Visible" })

            files.setFile(largestFile(25), FileState.Downloaded("/photo.jpg", 1))
            runCurrent()
            send(viewModel, MediaViewerEvent.Retry)
            assertEquals(2, files.calls.count { it == "download:${largestFile(25)}:Visible" })
        }

    @Test
    fun `a photo can be shared and saved, not forwarded or deleted, and not even shared from a protected chat`() =
        runTest {
            files.setFile(largestFile(25), FileState.Downloaded("/photo.jpg", 1))
            val viewModel = opened(photoId = 25)
            assertTrue(viewModel.content.actions.canSave)
            assertFalse(viewModel.content.actions.run { canForward || canDelete })

            viewModel.effects.test {
                send(viewModel, MediaViewerEvent.Share)
                assertTrue(awaitItem() is MediaViewerEffect.ShareFile)
                send(viewModel, MediaViewerEvent.Save)
                assertEquals(MediaViewerEffect.SavedToGallery, awaitItem())
            }
            chats.chats.value = mapOf(ADA to MediaFixtures.chat(ADA, "Ada").copy(hasProtectedContent = true))
            runCurrent()

            assertFalse(viewModel.content.actions.canSave)
        }

    private fun TestScope.create(
        photoId: Long,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = ProfilePhotoViewerViewModel(
        route = ProfilePhotoViewerRoute(ADA, photoId),
        savedStateHandle = handle,
        profileRepository = profiles,
        userRepository = users,
        chatRepository = chats,
        fileRepository = files,
        sharedStorage = FakeSharedStorageRepository(),
        autoDownload = flowOf(AutoDownloadRules(photos = true, videos = true, videoSizeLimit = Long.MAX_VALUE)),
        mapper = MediaItemMapper(FakeWallClock(MediaFixtures.NOW), FakeTimePatterns()) { Locale.US },
        dispatcher = StandardTestDispatcher(testScheduler),
        applicationScope = backgroundScope,
    )

    private fun TestScope.opened(
        photoId: Long,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = create(photoId, handle).also { collect(it) }

    private fun TestScope.collect(viewModel: ProfilePhotoViewerViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        runCurrent()
    }

    private fun TestScope.send(
        viewModel: ProfilePhotoViewerViewModel,
        event: MediaViewerEvent,
    ) {
        viewModel.onEvent(event)
        runCurrent()
    }

    private val ProfilePhotoViewerViewModel.content get() = uiState.value as MediaViewerUiState.Content
    private val ProfilePhotoViewerViewModel.position
        get() = content.count?.positionOf(content.currentIndex)?.let { it.number to it.total }
}
