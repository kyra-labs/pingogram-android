package dev.kyralabs.pingogram.core.demo

import dev.kyralabs.pingogram.core.tdlib.TdResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Photo walks' slow mode in the demo: the wait after an own message, the refusal during it, and who it spares. */
@OptIn(ExperimentalCoroutinesApi::class)
class DemoSlowModeTest {
    @TempDir
    lateinit var dir: File

    private lateinit var harness: DemoTestHarness

    @BeforeEach
    fun setUp() {
        harness = DemoTestHarness(dir)
    }

    private fun TestScope.client() = with(harness) { start() }

    private suspend fun TestScope.joined(): Pair<DemoTdlibClient, MutableList<TdApi.Update>> {
        val (client, updates) = client()
        client.ask(TdApi.JoinChatByInviteLink(DemoData.PHOTO_WALKS_LINK))
        runCurrent()
        return client to updates
    }

    private suspend fun DemoTdlibClient.write(
        chatId: Long,
        text: String,
        options: TdApi.MessageSendOptions? = null,
    ) = send(TdApi.SendMessage(chatId, null, null, options, null, plainText(text)))

    private suspend fun DemoTdlibClient.secondsLeft() =
        ask(TdApi.GetSupergroupFullInfo(DemoData.PHOTO_WALKS)).slowModeDelayExpiresIn

    private suspend fun DemoTdlibClient.messageCount(chatId: Long) =
        ask(TdApi.GetChatHistory(chatId, 0, 0, 50, false)).totalCount

    @Test
    fun `joining Photo walks shows its 30 second slow mode and starts no wait`() =
        runTest {
            val (client, _) = joined()

            val group = client.ask(TdApi.GetSupergroup(DemoData.PHOTO_WALKS))
            val info = client.ask(TdApi.GetSupergroupFullInfo(DemoData.PHOTO_WALKS))

            assertTrue(group.isSlowModeEnabled)
            assertEquals(30, info.slowModeDelay)
            assertEquals(0.0, info.slowModeDelayExpiresIn)
        }

    @Test
    fun `the user's own message starts the wait, which is announced and counts down with the clock`() =
        runTest {
            val (client, updates) = joined()
            updates.clear()

            client.write(DemoData.PHOTO_WALKS_CHAT, "Hello")
            runCurrent()

            val announced = updates.filterIsInstance<TdApi.UpdateSupergroupFullInfo>().single()
            assertEquals(DemoData.PHOTO_WALKS, announced.supergroupId)
            assertEquals(30.0, announced.supergroupFullInfo.slowModeDelayExpiresIn)
            harness.now += 12
            assertEquals(18.0, client.secondsLeft())
            harness.now += 18
            assertEquals(0.0, client.secondsLeft())
        }

    @Test
    fun `a second message during the wait is refused with the seconds left, and goes once it is over`() =
        runTest {
            val (client, _) = joined()
            client.write(DemoData.PHOTO_WALKS_CHAT, "First")
            val before = client.messageCount(DemoData.PHOTO_WALKS_CHAT)
            harness.now += 12

            val refused = client.write(DemoData.PHOTO_WALKS_CHAT, "Second")

            val error = assertInstanceOf(TdResult.Failure::class.java, refused).error
            assertEquals(429 to "Too Many Requests: retry after 18", error.code to error.message)
            assertEquals(before, client.messageCount(DemoData.PHOTO_WALKS_CHAT))

            harness.now += 18
            assertInstanceOf(TdResult.Success::class.java, client.write(DemoData.PHOTO_WALKS_CHAT, "Second"))
            assertEquals(before + 1, client.messageCount(DemoData.PHOTO_WALKS_CHAT))
        }

    @Test
    fun `a scheduled message is accepted during the wait and neither starts nor extends it`() =
        runTest {
            val (client, _) = joined()
            val later =
                TdApi.MessageSendOptions().apply {
                    schedulingState = TdApi.MessageSchedulingStateSendAtDate(DemoTestHarness.NOW + 3_600, 0)
                }

            val first = client.write(DemoData.PHOTO_WALKS_CHAT, "Scheduled", later)
            assertEquals(0.0, client.secondsLeft())
            client.write(DemoData.PHOTO_WALKS_CHAT, "Now")
            harness.now += 10
            val second = client.write(DemoData.PHOTO_WALKS_CHAT, "Also scheduled", later)

            assertInstanceOf(TdResult.Success::class.java, first)
            assertInstanceOf(TdResult.Success::class.java, second)
            assertEquals(20.0, client.secondsLeft())
        }

    @Test
    fun `the creator of a group waits for no slow mode`() =
        runTest {
            val (client, _) = client()
            client.ask(TdApi.SetChatSlowModeDelay(DemoData.FORUM_CHAT, 60))

            val first = client.write(DemoData.FORUM_CHAT, "First")
            val second = client.write(DemoData.FORUM_CHAT, "Second")

            assertInstanceOf(TdResult.Success::class.java, first)
            assertInstanceOf(TdResult.Success::class.java, second)
            val info = client.ask(TdApi.GetSupergroupFullInfo(DemoData.FORUM))
            assertEquals(60 to 0.0, info.slowModeDelay to info.slowModeDelayExpiresIn)
        }

    @Test
    fun `a chat without slow mode refuses nothing`() =
        runTest {
            val (client, _) = client()

            val first = client.write(DemoData.ADA_CHAT, "First")
            val second = client.write(DemoData.ADA_CHAT, "Second")

            assertInstanceOf(TdResult.Success::class.java, first)
            assertInstanceOf(TdResult.Success::class.java, second)
        }

    @Test
    fun `the wait survives a restart of the demo`() =
        runTest {
            val (client, _) = joined()
            client.write(DemoData.PHOTO_WALKS_CHAT, "Hello")
            harness.now += 12

            val (restarted, _) = client()

            assertEquals(18.0, restarted.secondsLeft())
            assertInstanceOf(TdResult.Failure::class.java, restarted.write(DemoData.PHOTO_WALKS_CHAT, "Again"))
        }
}
