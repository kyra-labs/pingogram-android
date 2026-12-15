package dev.kyralabs.pingogram.feature.chat.ui.panel

import dev.kyralabs.pingogram.core.domain.model.EmojiKeyword
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [emojiQueryAt] and [EmojiSuggestionState]: which ":" words suggest emoji, and when they are asked for. */
@OptIn(ExperimentalCoroutinesApi::class)
class EmojiSuggestionStateTest {
    private val repository = FakeEmojiSearchRepository()
    private val state = EmojiSuggestionState(repository)

    @Test
    fun `a word after a colon at the start or after a space, up to the cursor`() {
        assertEquals(EmojiQuery("cat", 0, 4), emojiQueryAt(":cat", 4))
        assertEquals(EmojiQuery("ca", 3, 6), emojiQueryAt("hi :cat", 6))
        assertEquals(EmojiQuery("кот", 5, 9), emojiQueryAt("ну и\n:кот", 9))
        assertEquals(EmojiQuery("100", 0, 4), emojiQueryAt(":100 ", 4))
    }

    @Test
    fun `no word for a time, a link, a smiley, a label, one letter, a space or a long word`() {
        assertNull(emojiQueryAt("at 12:30", 8))
        assertNull(emojiQueryAt("https://ex", 10))
        assertNull(emojiQueryAt("ok :)", 5))
        assertNull(emojiQueryAt("Note:ab", 7))
        assertNull(emojiQueryAt(":c", 2))
        assertNull(emojiQueryAt(":cat ", 5))
        assertNull(emojiQueryAt(":" + "a".repeat(MAX_EMOJI_QUERY + 1), MAX_EMOJI_QUERY + 2))
        assertNull(emojiQueryAt(":cat", -1))
    }

    @Test
    fun `asks once the text settles, lowercase, and keeps the last emoji while the next are asked for`() =
        runTest {
            val shown = collected()
            repository.found["ca"] = listOf(EmojiKeyword("🐈", "cat"))
            repository.found["cat"] = listOf(EmojiKeyword("😺", "cat"))

            state.onTextChanged(":C", 2, listOf("en-GB"))
            advanceTimeBy(100)
            state.onTextChanged(":Ca", 3, listOf("en-GB"))
            advanceTimeBy(151)
            runCurrent()
            assertEquals(listOf("🐈"), shown.last().map { it.emoji })

            state.onTextChanged(":Cat", 4, listOf("en-GB"))
            runCurrent()
            assertEquals(listOf("🐈"), shown.last().map { it.emoji })
            advanceTimeBy(151)
            runCurrent()
            assertEquals(listOf("😺"), shown.last().map { it.emoji })
            assertEquals(listOf("ca" to listOf("en-GB"), "cat" to listOf("en-GB")), repository.searches)
        }

    @Test
    fun `none once the word ends or the search fails, at most the limit`() =
        runTest {
            val shown = collected()
            repository.found["sun"] = List(MAX_EMOJI_SUGGESTIONS + 5) { EmojiKeyword("☀$it", "sun") }

            state.onTextChanged(":sun", 4, emptyList())
            advanceTimeBy(151)
            runCurrent()
            assertEquals(MAX_EMOJI_SUGGESTIONS, shown.last().size)

            state.onTextChanged(":sun ", 5, emptyList())
            runCurrent()
            assertEquals(emptyList<EmojiKeyword>(), shown.last())

            state.onTextChanged(":rain", 5, emptyList())
            advanceTimeBy(151)
            runCurrent()
            assertEquals(emptyList<EmojiKeyword>(), shown.last())
        }

    private fun TestScope.collected(): List<ImmutableList<EmojiKeyword>> {
        val shown = mutableListOf<ImmutableList<EmojiKeyword>>()
        backgroundScope.launch { state.emoji.collect { shown += it } }
        runCurrent()
        return shown
    }
}
