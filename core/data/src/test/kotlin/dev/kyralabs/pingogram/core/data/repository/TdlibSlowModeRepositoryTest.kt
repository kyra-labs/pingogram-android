package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.SlowMode
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.chat
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.supergroup
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.updateSupergroup
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.seconds

/**
 * [TdlibSlowModeRepository] on a [FakeTdlibClient] and the test's virtual clock: which chats have slow mode, the
 * deadline made of the seconds left, and when the full info is asked again (never on a timer).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibSlowModeRepositoryTest {
    private val client = FakeTdlibClient()

    /** The repository under test: one per test, made in the test's scope. */
    private var made: TdlibSlowModeRepository? = null

    private fun TestScope.repository() =
        made ?: TdlibSlowModeRepository(client, backgroundScope, testScheduler.timeSource).also { made = it }

    /** The values of one collection of the group's slow mode, as far as they have come. */
    private class Collected(
        val values: List<SlowMode?>,
        val job: Job,
    )

    private fun TestScope.collectSlowMode(): Collected {
        val values = mutableListOf<SlowMode?>()
        val flow = repository().slowMode(CHAT)
        val job = backgroundScope.launch { flow.toList(values) }
        runCurrent()
        return Collected(values, job)
    }

    private fun chatOfType(type: TdApi.ChatType) =
        client.on(TdApi.GetChat::class, TdResult.Success(chat(id = CHAT, type = type)))

    private fun group(slowMode: Boolean) = supergroup(id = GROUP).also { it.isSlowModeEnabled = slowMode }

    private fun scriptGroup(slowMode: Boolean = true) {
        chatOfType(TdApi.ChatTypeSupergroup(GROUP, false))
        client.on(TdApi.GetSupergroup::class, TdResult.Success(group(slowMode)))
    }

    private fun fullInfo(
        delay: Int = DELAY,
        expiresIn: Double = 0.0,
    ) = TdApi.SupergroupFullInfo().also {
        it.slowModeDelay = delay
        it.slowModeDelayExpiresIn = expiresIn
    }

    private fun scriptFullInfo(
        delay: Int = DELAY,
        expiresIn: Double = 0.0,
    ) = client.on(TdApi.GetSupergroupFullInfo::class, TdResult.Success(fullInfo(delay, expiresIn)))

    private fun fullInfoRequests() = client.sentOf<TdApi.GetSupergroupFullInfo>().size

    @Test
    fun `chats other than groups have no slow mode and ask for no full info`() =
        runTest {
            val types =
                listOf(
                    TdApi.ChatTypePrivate(42),
                    TdApi.ChatTypeBasicGroup(8),
                    TdApi.ChatTypeSupergroup(GROUP, true),
                )
            for (type in types) {
                chatOfType(type)

                assertEquals(listOf<SlowMode?>(null), repository().slowMode(CHAT).toList())
            }
            assertTrue(client.sentOf<TdApi.GetSupergroup>().isEmpty())
            assertEquals(0, fullInfoRequests())
        }

    @Test
    fun `a chat TDLib does not know has no slow mode`() =
        runTest {
            client.on(TdApi.GetChat::class, TdResult.Failure(TdError(400, "Chat not found")))

            assertEquals(listOf<SlowMode?>(null), repository().slowMode(CHAT).toList())
            assertEquals(0, fullInfoRequests())
        }

    @Test
    fun `a group without slow mode asks for no full info`() =
        runTest {
            scriptGroup(slowMode = false)

            val collected = collectSlowMode()

            assertEquals(listOf<SlowMode?>(null), collected.values)
            assertEquals(GROUP, client.sentOf<TdApi.GetSupergroup>().single().supergroupId)
            assertEquals(0, fullInfoRequests())
        }

    @Test
    fun `a user who may send has the delay and no deadline`() =
        runTest {
            scriptGroup()
            scriptFullInfo()

            val collected = collectSlowMode()

            assertEquals(listOf<SlowMode?>(SlowMode(DELAY, null)), collected.values)
            assertEquals(GROUP, client.sentOf<TdApi.GetSupergroupFullInfo>().single().supergroupId)
        }

    @Test
    fun `the seconds left become a deadline that runs down without asking again`() =
        runTest {
            scriptGroup()
            scriptFullInfo(expiresIn = 12.5)

            val collected = collectSlowMode()
            val slowMode = checkNotNull(collected.values.single())

            assertEquals(DELAY, slowMode.delaySeconds)
            assertEquals(12.5.seconds, slowMode.wait)
            advanceTimeBy(5_000)
            runCurrent()
            assertEquals(7.5.seconds, slowMode.wait)
            assertEquals(1, fullInfoRequests())
            assertEquals(1, collected.values.size)
        }

    @Test
    fun `the full info is asked once more when the wait ends, and no more after that`() =
        runTest {
            scriptGroup()
            scriptFullInfo(expiresIn = 12.5)
            val collected = collectSlowMode()
            scriptFullInfo()

            advanceTimeBy(12_499)
            runCurrent()
            assertEquals(1, fullInfoRequests())
            advanceTimeBy(1)
            runCurrent()

            assertEquals(2, fullInfoRequests())
            assertEquals(SlowMode(DELAY, null), collected.values.last())
            assertEquals(2, collected.values.size)
            advanceTimeBy(60_000)
            runCurrent()
            assertEquals(2, fullInfoRequests())
            assertEquals(2, collected.values.size)
        }

    @Test
    fun `a refresh of the chat asks again, one of another chat does not`() =
        runTest {
            scriptGroup()
            scriptFullInfo()
            val collected = collectSlowMode()
            scriptFullInfo(expiresIn = 20.0)

            repository().refresh(CHAT + 1)
            runCurrent()
            assertEquals(1, fullInfoRequests())
            repository().refresh(CHAT)
            runCurrent()

            assertEquals(2, fullInfoRequests())
            assertEquals(2, collected.values.size)
            assertEquals(20.seconds, checkNotNull(collected.values.last()).wait)
        }

    @Test
    fun `a change of this group's full info asks again, one of another group does not`() =
        runTest {
            scriptGroup()
            scriptFullInfo()
            val collected = collectSlowMode()
            scriptFullInfo(delay = 60)

            client.emit(TdApi.UpdateSupergroupFullInfo(GROUP + 1, fullInfo(delay = 60)))
            runCurrent()
            assertEquals(1, fullInfoRequests())
            client.emit(TdApi.UpdateSupergroupFullInfo(GROUP, fullInfo(delay = 60)))
            runCurrent()

            assertEquals(2, fullInfoRequests())
            assertEquals(listOf<SlowMode?>(SlowMode(DELAY, null), SlowMode(60, null)), collected.values)
        }

    @Test
    fun `slow mode turned off and on again is followed`() =
        runTest {
            scriptGroup()
            scriptFullInfo()
            val collected = collectSlowMode()

            scriptGroup(slowMode = false)
            client.emit(updateSupergroup(group(slowMode = false)))
            runCurrent()
            assertEquals(2, collected.values.size)
            assertNull(collected.values.last())
            assertEquals(1, fullInfoRequests())

            scriptGroup()
            client.emit(updateSupergroup(group(slowMode = true)))
            runCurrent()

            assertEquals(SlowMode(DELAY, null), collected.values.last())
            assertEquals(3, collected.values.size)
            assertEquals(2, fullInfoRequests())
        }

    @Test
    fun `a failed request keeps the last value until one succeeds`() =
        runTest {
            scriptGroup()
            scriptFullInfo()
            val collected = collectSlowMode()
            client.on(TdApi.GetSupergroupFullInfo::class, TdResult.Failure(TdError(500, "Request aborted")))

            repository().refresh(CHAT)
            runCurrent()
            assertEquals(2, fullInfoRequests())
            assertEquals(listOf<SlowMode?>(SlowMode(DELAY, null)), collected.values)

            scriptFullInfo(delay = 60)
            repository().refresh(CHAT)
            runCurrent()

            assertEquals(listOf<SlowMode?>(SlowMode(DELAY, null), SlowMode(60, null)), collected.values)
        }

    @Test
    fun `a delay of zero is no slow mode, whatever the group says`() =
        runTest {
            scriptGroup()
            scriptFullInfo(delay = 0)

            val collected = collectSlowMode()

            assertEquals(listOf<SlowMode?>(null), collected.values)
            assertEquals(1, fullInfoRequests())
        }

    @Test
    fun `a wait about to end is not asked about in a tight loop`() =
        runTest {
            scriptGroup()
            scriptFullInfo(expiresIn = 0.001)
            collectSlowMode()
            scriptFullInfo()

            advanceTimeBy(49)
            runCurrent()
            assertEquals(1, fullInfoRequests())
            advanceTimeBy(1)
            runCurrent()

            assertEquals(2, fullInfoRequests())
        }

    @Test
    fun `nothing is asked once the collection is cancelled`() =
        runTest {
            scriptGroup()
            scriptFullInfo(expiresIn = 12.5)
            val collected = collectSlowMode()

            collected.job.cancel()
            runCurrent()
            advanceTimeBy(60_000)
            repository().refresh(CHAT)
            client.emit(TdApi.UpdateSupergroupFullInfo(GROUP, fullInfo()))
            runCurrent()

            assertEquals(1, fullInfoRequests())
            assertEquals(1, collected.values.size)
        }

    private companion object {
        const val CHAT = -100L
        const val GROUP = 200L
        const val DELAY = 30
    }
}
