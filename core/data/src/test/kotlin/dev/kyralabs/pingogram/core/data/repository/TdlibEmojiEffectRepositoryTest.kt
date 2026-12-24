package dev.kyralabs.pingogram.core.data.repository

import app.cash.turbine.test
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.EmojiEffectTap
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.file
import dev.kyralabs.pingogram.core.testing.TdApiFixtures.sticker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** [TdlibEmojiEffectRepository] on a [FakeTdlibClient]: the user's taps and their answers, and the other person's. */
@OptIn(ExperimentalCoroutinesApi::class)
class TdlibEmojiEffectRepositoryTest {
    private val client = FakeTdlibClient()

    private fun TestScope.repository() = TdlibEmojiEffectRepository(client, backgroundScope)

    private fun effect(fileId: Int) = sticker(TdApi.StickerFormatTgs(), emoji = "🎉", file = file(id = fileId))

    @Test
    fun `a tap asks TDLib about its message and answers the effect to play`() =
        runTest {
            client.on(TdApi.ClickAnimatedEmojiMessage::class, TdResult.Success(effect(fileId = 7)))

            val effect = (repository().tap(CHAT, MESSAGE) as Outcome.Success).value

            val request = client.sentOf<TdApi.ClickAnimatedEmojiMessage>().single()
            assertEquals(CHAT to MESSAGE, request.chatId to request.messageId)
            assertEquals(7, effect?.file?.id)
            assertEquals(StickerFormat.Tgs, effect?.format)
        }

    @Test
    fun `every quick tap goes to TDLib, which spaces and counts them itself`() =
        runTest {
            client.on(TdApi.ClickAnimatedEmojiMessage::class, TdResult.Success(effect(fileId = 7)))
            val repository = repository()

            repeat(3) { repository.tap(CHAT, MESSAGE) }

            assertEquals(3, client.sentOf<TdApi.ClickAnimatedEmojiMessage>().size)
        }

    @Test
    fun `TDLib's 404 is an answer, no effect, and any other error a failure`() =
        runTest {
            client.on(TdApi.ClickAnimatedEmojiMessage::class, TdResult.Failure(TdError(404, "Not Found")))
            assertEquals(Outcome.Success(null), repository().tap(CHAT, MESSAGE))

            client.on(TdApi.ClickAnimatedEmojiMessage::class, TdResult.Failure(TdError(500, "Request aborted")))
            assertEquals(
                Outcome.Failure(DomainError.Unknown(500, "Request aborted")),
                repository().tap(CHAT, MESSAGE),
            )
        }

    @Test
    fun `the other person's taps come as events, each with its message and effect`() =
        runTest {
            repository().taps.test {
                client.emit(TdApi.UpdateAnimatedEmojiMessageClicked(CHAT, MESSAGE, effect(fileId = 7)))
                client.emit(TdApi.UpdateAnimatedEmojiMessageClicked(CHAT, MESSAGE, effect(fileId = 8)))

                assertEquals(listOf(7, 8), List(2) { awaitTap(awaitItem()) })
            }
        }

    @Test
    fun `a tap that came while nobody collected never comes later`() =
        runTest {
            val repository = repository()
            repository.taps.test { cancel() }
            client.emit(TdApi.UpdateAnimatedEmojiMessageClicked(CHAT, MESSAGE, effect(fileId = 7)))
            runCurrent()

            repository.taps.test {
                runCurrent()
                expectNoEvents()
                client.emit(TdApi.UpdateAnimatedEmojiMessageClicked(CHAT, MESSAGE, effect(fileId = 8)))
                assertEquals(8, awaitTap(awaitItem()))
            }
        }

    /** The effect's file id, once [tap] is known to be for the test's message. */
    private fun awaitTap(tap: EmojiEffectTap): Int {
        assertEquals(CHAT to MESSAGE, tap.chatId to tap.messageId)
        return tap.effect.file.id
    }

    private companion object {
        const val CHAT = 100L
        const val MESSAGE = 9L
    }
}
