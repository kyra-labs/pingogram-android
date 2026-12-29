package dev.kyralabs.pingogram.feature.profile.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.data.repository.OpenChats
import dev.kyralabs.pingogram.core.data.repository.TdlibBlockListRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageActionRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSearchRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSecretChatRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibSharedMediaRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserProfileRepository
import dev.kyralabs.pingogram.core.data.repository.TdlibUserRepository
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeCheckMiniApp
import dev.kyralabs.pingogram.core.testing.FakeIdVisibilityRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/**
 * The photo a profile shows where the user's list of photos leaves it out, in [ProfileViewModel]'s state: through the
 * real TDLib repositories on a [FakeTdlibClient], as [ProfileViewModelTest].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileUnlistedPhotoTest {
    private val client = FakeTdlibClient()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    /** The view models the test made, whose scopes end with it, before the main dispatcher is reset. */
    private val created = mutableListOf<ProfileViewModel>()

    @AfterEach
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private val ada =
        TdApiFixtures.user(
            id = ADA,
            firstName = "Ada",
            lastName = "Lovelace",
            usernames = listOf("ada"),
            phoneNumber = "447700900123",
            status = TdApi.UserStatusOnline((NOW.epochSecond + 60).toInt()),
            profilePhoto = TdApiFixtures.profilePhoto(),
            isContact = true,
        )

    private fun fullInfo() =
        TdApi.UserFullInfo().also {
            it.bio = TdApiFixtures.formattedText("Mathematician")
            it.birthdate = TdApi.Birthdate(10, 12, 1815)
        }

    /** Answers what opening a profile asks TDLib for: the full info, the private chat, the photos, the media. */
    private fun answerProfile(
        user: TdApi.User = ada,
        info: TdResult<TdApi.UserFullInfo> = TdResult.Success(fullInfo()),
        muted: Boolean = false,
    ) {
        client.on(TdApi.GetUser::class, TdResult.Success(user))
        client.on(TdApi.GetUserFullInfo::class, info)
        val settings =
            TdApiFixtures.chatNotificationSettings(
                useDefaultMuteFor = false,
                muteFor = if (muted) Int.MAX_VALUE else 0,
            )
        val chat =
            TdApiFixtures.chat(
                id = user.id,
                type = TdApi.ChatTypePrivate(user.id),
                notificationSettings = settings,
            )
        client.on(TdApi.CreatePrivateChat::class) { request ->
            client.emit(TdApiFixtures.updateNewChat(chat))
            TdResult.Success(chat.takeIf { request.userId == user.id } ?: chat)
        }
        client.on(TdApi.GetUserProfilePhotos::class, TdResult.Success(TdApi.ChatPhotos(0, emptyArray())))
        client.on(
            TdApi.SearchChatMessages::class,
            TdResult.Success(TdApi.FoundChatMessages(0, emptyArray(), 0)),
        )
    }

    private val idVisibility = FakeIdVisibilityRepository()

    private val clock =
        object : WallClock {
            override val minutes = MutableStateFlow(NOW)

            override fun now(): Instant = NOW

            override fun zone(): ZoneId = ZoneOffset.UTC
        }

    private val patterns =
        object : TimePatterns {
            override fun is24HourClock() = false

            override fun bestPattern(
                locale: Locale,
                skeleton: String,
            ) = mapOf("hm" to "h:mm a", "Hm" to "HH:mm", "MMMd" to "MMM d", "yMd" to "M/d/y", "yMMMd" to "MMM d, y")
                .plus("yMMMMd" to "MMMM d, y")
                .plus("MMMMd" to "MMMM d")[skeleton] ?: error("No pattern for $skeleton")
        }

    private suspend fun TestScope.viewModel(
        userId: Long = ADA,
        handle: SavedStateHandle = SavedStateHandle(),
        myId: Long = ME,
    ): ProfileViewModel {
        val users = TdlibUserRepository(client, backgroundScope)
        val chats = TdlibChatRepository(client, backgroundScope, StandardTestDispatcher(testScheduler), OpenChats())
        runCurrent()
        client.emit(TdApiFixtures.myIdOption(myId))
        runCurrent()
        val viewModel =
            ProfileViewModel(
                userId = userId,
                savedStateHandle = handle,
                userRepository = users,
                profileRepository = TdlibUserProfileRepository(client, backgroundScope),
                secretChatRepository = TdlibSecretChatRepository(client, backgroundScope),
                chatRepository = chats,
                blockListRepository = TdlibBlockListRepository(client),
                messageActionRepository = TdlibMessageActionRepository(client),
                sharedMediaRepository = TdlibSharedMediaRepository(client),
                searchRepository = TdlibSearchRepository(client, chats, users),
                idVisibility = idVisibility,
                checkMiniApp = FakeCheckMiniApp(),
                clock = clock,
                timePatterns = patterns,
                dispatcher = StandardTestDispatcher(testScheduler),
                locale = { Locale.US },
            )
        created += viewModel
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.media.collect {} }
        runCurrent()
        return viewModel
    }

    private val ProfileViewModel.content get() = uiState.value as ProfileUiState.Content

    @Test
    fun `a photo the user's list leaves out is known in all its sizes, and is no photo of the carousel`() =
        runTest {
            val sizes = arrayOf(TdApiFixtures.photoSize("a", 160, 160), TdApiFixtures.photoSize("d", 1280, 1280))
            val personal = TdApi.ChatPhoto(9, 0, null, sizes, null, null, null)
            answerProfile(info = TdResult.Success(fullInfo().also { it.personalPhoto = personal }))
            val viewModel = viewModel()

            val photos = viewModel.content.photos
            assertEquals(9L, photos.unlisted?.id)
            assertEquals(listOf(160, 1280), photos.sizesOf(9)?.sizes?.map { it.width })
            assertEquals(null, photos.sizesOf(8))
            assertTrue(photos.items.none { it.id == 9L })

            // The user's own photo shows again: nothing is left out of the list.
            client.emit(TdApi.UpdateUserFullInfo(ADA, fullInfo()))
            runCurrent()
            assertEquals(null, viewModel.content.photos.unlisted)
        }

    private companion object {
        const val ADA = 42L
        const val ME = 1L

        val NOW: Instant = Instant.parse("2026-10-18T09:41:30Z")
    }
}
