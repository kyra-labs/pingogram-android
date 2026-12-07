package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.AuthStep
import dev.kyralabs.pingogram.core.domain.model.ChatListType
import dev.kyralabs.pingogram.core.domain.model.DeviceAccount
import dev.kyralabs.pingogram.core.domain.model.UnreadChatCount
import dev.kyralabs.pingogram.core.domain.model.UnreadMessageCount
import dev.kyralabs.pingogram.core.domain.repository.AccountRepositories
import dev.kyralabs.pingogram.core.domain.repository.AuthRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatCountRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

/** An account's row in the account switcher ([deviceAccountOf]). */
class DeviceAccountOfTest {
    @Test
    fun `an account's unread chats leave out its locked chats, as its count without them says`() =
        runTest {
            // TDLib counts 5 unread chats in the main list; 2 of them are locked.
            val tdlib = UnreadChatCount(10, 5, 4, 0, 0)
            val withoutLocked = UnreadChatCount(8, 3, 2, 0, 0)
            val repositories =
                proxy<AccountRepositories> { name ->
                    when (name) {
                        "authRepository" -> signedIn()
                        "userRepository" -> users()
                        "chatRepository" -> chats(tdlib)
                        "chatCountRepository" -> counts(withoutLocked)
                        else -> null
                    }
                }

            assertEquals(DeviceAccount(1, null, 3, isActive = true), deviceAccountOf(repositories, 1, true).first())
        }

    private fun signedIn(): AuthRepository = proxy { name -> flowOf(AuthStep.Ready).takeIf { name == "getAuthStep" } }

    /** TDLib's [main] count, which the row must not show. */
    private fun chats(main: UnreadChatCount): ChatRepository =
        proxy { name -> flowOf(main).takeIf { name == "unreadChatCount" } }

    private fun users(): UserRepository =
        proxy { name ->
            when (name) {
                "getMyUserId" -> MutableStateFlow<Long?>(null)
                "getProfiles" -> flowOf(persistentMapOf<Long, Any>())
                else -> null
            }
        }

    private fun counts(main: UnreadChatCount) =
        object : ChatCountRepository {
            override fun unreadChatCount(list: ChatListType): Flow<UnreadChatCount> =
                flowOf(if (list == ChatListType.Main) main else UnreadChatCount.None)

            override fun unreadMessageCount(list: ChatListType): Flow<UnreadMessageCount> =
                flowOf(UnreadMessageCount.None)
        }

    private inline fun <reified T> proxy(crossinline answer: (String) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
            when (method.name) {
                "equals" -> self === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(self)
                "toString" -> T::class.java.simpleName
                else -> answer(method.name)
            }
        } as T
}
