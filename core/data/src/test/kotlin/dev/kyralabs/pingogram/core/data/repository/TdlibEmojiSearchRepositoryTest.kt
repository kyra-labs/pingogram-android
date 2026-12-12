package dev.kyralabs.pingogram.core.data.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.EmojiKeyword
import dev.kyralabs.pingogram.core.tdlib.TdError
import dev.kyralabs.pingogram.core.tdlib.TdResult
import dev.kyralabs.pingogram.core.testing.FakeTdlibClient
import kotlinx.coroutines.test.runTest
import org.drinkless.tdlib.TdApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

/** [TdlibEmojiSearchRepository]: TDLib's emoji search, ordered for the composer's suggestions. */
class TdlibEmojiSearchRepositoryTest {
    private val client = FakeTdlibClient()
    private val repository = TdlibEmojiSearchRepository(client)

    private fun found(vararg pairs: Pair<String, String>) =
        TdApi.EmojiKeywords(pairs.map { (emoji, keyword) -> TdApi.EmojiKeyword(emoji, keyword) }.toTypedArray())

    @Test
    fun `asks with the text and the languages`() =
        runTest {
            client.on(TdApi.SearchEmojis::class, TdResult.Success(found()))

            repository.searchEmojis("cat", listOf("de-DE", "en-US"))

            val sent = client.sentOf<TdApi.SearchEmojis>().single()
            assertEquals("cat", sent.text)
            assertEquals(listOf("de-DE", "en-US"), sent.inputLanguageCodes.toList())
        }

    @Test
    fun `the exact keyword comes first, then shorter keywords, each emoji once`() =
        runTest {
            client.on(
                TdApi.SearchEmojis::class,
                TdResult.Success(
                    found("😹" to "catjoy", "🐈" to "cats", "😺" to "Cat", "🐈" to "cat", "🙀" to "catty"),
                ),
            )

            val result = repository.searchEmojis("cat", emptyList())

            assertEquals(
                listOf(
                    EmojiKeyword("😺", "Cat"),
                    EmojiKeyword("🐈", "cat"),
                    EmojiKeyword("🙀", "catty"),
                    EmojiKeyword("😹", "catjoy"),
                ),
                (result as Outcome.Success).value,
            )
        }

    @Test
    fun `fails as TDLib does`() =
        runTest {
            client.on(TdApi.SearchEmojis::class, TdResult.Failure(TdError(400, "BAD_REQUEST")))

            assertInstanceOf(Outcome.Failure::class.java, repository.searchEmojis("cat", emptyList()))
        }
}
