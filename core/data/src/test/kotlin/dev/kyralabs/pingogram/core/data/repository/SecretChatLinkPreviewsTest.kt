package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeLinkPreviewSettingsRepository
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import dev.kyralabs.pingogram.core.testing.TdApiFixtures
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SecretChatLinkPreviewsTest {
    private val client = FakeTdlibClient()
    private val settings = FakeLinkPreviewSettingsRepository()
    private val previews = SecretChatLinkPreviews(client, settings)

    private fun answerChat(type: TdApi.ChatType) =
        client.on(TdApi.GetChat::class, TdResult.Success(TdApiFixtures.chat(id = CHAT, type = type)))

    @Test
    fun `a secret chat gets no link preview until the user allows them`() =
        runTest {
            answerChat(TdApi.ChatTypeSecret(3, 42))

            assertTrue(previews.optionsFor(CHAT)!!.isDisabled)

            settings.setSecretChatPreviews(true)
            assertNull(previews.optionsFor(CHAT))
        }

    @Test
    fun `other chats keep TDLib's default`() =
        runTest {
            answerChat(TdApi.ChatTypePrivate(42))

            assertNull(previews.optionsFor(CHAT))
        }

    @Test
    fun `a chat TDLib cannot find keeps TDLib's default`() =
        runTest {
            assertNull(previews.optionsFor(CHAT))
        }

    private val chosen =
        LinkPreviewOptions(url = "https://example.com/a", forceLargeMedia = true, showAboveText = true)

    private suspend fun optionsForChosen(): List<Any>? =
        previews.optionsFor(CHAT, chosen)?.let {
            listOf(it.isDisabled, it.url, it.forceSmallMedia, it.forceLargeMedia, it.showAboveText)
        }

    @Test
    fun `other chats get what was chosen`() =
        runTest {
            answerChat(TdApi.ChatTypePrivate(42))

            assertEquals(listOf<Any>(false, "https://example.com/a", false, true, true), optionsForChosen())
        }

    @Test
    fun `a secret chat gets what was chosen only once the user allows previews`() =
        runTest {
            answerChat(TdApi.ChatTypeSecret(3, 42))

            assertEquals(listOf<Any>(true, "", false, false, false), optionsForChosen())

            settings.setSecretChatPreviews(true)
            assertEquals(listOf<Any>(false, "https://example.com/a", false, true, true), optionsForChosen())
        }

    private companion object {
        const val CHAT = 100L
    }
}
