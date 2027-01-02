package dev.kyralabs.pingogram.core.notifications

import dev.kyralabs.pingogram.core.data.repository.SecretChatLinkPreviews
import dev.kyralabs.pingogram.core.data.repository.TdlibMessageRepository
import dev.kyralabs.pingogram.core.domain.repository.AccountGraph
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.tdlib.AuthState
import dev.kyralabs.pingogram.core.tdlib.ConnectionState
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeBirthdayReminderRepository
import dev.kyralabs.pingogram.core.testing.FakeKeywordHitRepository
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeReminderRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.test.TestScope
import org.drinkless.tdlib.TdApi
import java.lang.reflect.Proxy

/**
 * One account of several on the device, on a TDLib of its own: chat [CHAT] and user [USER], whose photos are file
 * [PHOTO_FILE] in every account, as TDLib numbers each account's files from one. So only the TDLib that was asked
 * for the file tells whose picture a notification shows.
 */
internal class SwitchedAccount(
    scope: TestScope,
    val slot: Int,
    /** The chat's title, to tell the accounts' chats apart by name. */
    title: String = "Ada",
) {
    private val chat =
        TdApiFixtures.chat(
            id = CHAT,
            title = title,
            photo = TdApiFixtures.chatPhotoInfo(smallFileId = PHOTO_FILE),
        )
    val client =
        FakeTdlibClient(authState = AuthState.Ready, connectionState = ConnectionState.Ready).also { client ->
            client.on(TdApi.GetChat::class, TdResult.Success(chat))
            val photo = TdApiFixtures.profilePhoto(smallFileId = PHOTO_FILE)
            client.on(TdApi.GetUser::class, TdResult.Success(TdApiFixtures.user(id = USER, profilePhoto = photo)))
        }
    val harness = NotificationsHarness(scope, client, slot)
    val reminders = FakeReminderRepository()
    val birthdays = FakeBirthdayReminderRepository()
    val keywordHits = FakeKeywordHitRepository()
    private val messages =
        TdlibMessageRepository(
            client,
            scope.backgroundScope,
            SecretChatLinkPreviews(client, FakeLinkPreviewSettingsRepository()),
        )

    /** Whether this account's TDLib was asked for the photo's file. */
    val photoAsked: Boolean
        get() =
            client.sent.any { function ->
                (function as? TdApi.GetFile)?.fileId == PHOTO_FILE ||
                    (function as? TdApi.DownloadFile)?.fileId == PHOTO_FILE
            }

    val files get() = harness.files

    /** TDLib announces the chat, as it does once the chat list loads. */
    suspend fun announceChat() = client.emit(TdApiFixtures.updateNewChat(chat))

    val graph =
        AccountGraph(
            slot,
            Proxy.newProxyInstance(
                AccountRepositories::class.java.classLoader,
                arrayOf(AccountRepositories::class.java),
            ) { self, method, args ->
                when (method.name) {
                    "reminderRepository" -> reminders
                    "birthdayReminderRepository" -> birthdays
                    "keywordHitRepository" -> keywordHits
                    "authRepository" -> harness.auth
                    "chatRepository" -> harness.chats
                    "userRepository" -> harness.users
                    "groupRepository" -> harness.groups
                    "chatNoteRepository" -> harness.chatNotes
                    "messageRepository" -> messages
                    "chatLockRepository" -> harness.chatLock
                    "notificationRepository" -> harness.notifications
                    "fileRepository" -> harness.files
                    "equals" -> self === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(self)
                    "toString" -> "AccountRepositories($slot)"
                    else -> error("Not used: ${method.name}")
                }
            } as AccountRepositories,
        )

    companion object {
        const val CHAT = 100L
        const val USER = 42L
        const val PHOTO_FILE = 7
    }
}
