package dev.kyralabs.pingogram.feature.calls.ui

import dev.kyralabs.pingogram.core.domain.repository.ConferenceCallRepository
import dev.kyralabs.pingogram.core.domain.repository.ContactRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupCallRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.feature.calls.FakeConferenceCallRepository
import dev.kyralabs.pingogram.feature.calls.FakeGroupCallRepository
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Proxy

/** One account's parts for a call's screens; the contacts fail unless a test hands some in. */
internal fun callScreenAccount(
    groupCalls: GroupCallRepository = FakeGroupCallRepository(),
    conferences: ConferenceCallRepository = FakeConferenceCallRepository(),
    chats: GroupCallChats = GroupCallChats { flowOf(null) },
    users: UserRepository = FakeUserRepository(),
    contacts: ContactRepository = notUsed(),
) = CallScreenAccount(groupCalls, conferences, chats, users, contacts)

/** [CallScreenAccounts] whose call is [current]'s, while the screens show [shown]. */
internal fun callScreenAccounts(
    current: CallScreenAccount,
    shown: CallScreenAccount = current,
) = object : CallScreenAccounts {
    override fun current() = current

    override fun shown() = shown
}

/** An instance of [T] whose every method fails: for a part a test does not reach. */
internal inline fun <reified T : Any> notUsed(): T =
    Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
        error("Not used: ${method.name}")
    } as T
