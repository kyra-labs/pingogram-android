package dev.kyralabs.pingogram.feature.chat.ui.panel

import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.domain.model.EmojiKeyword
import dev.kyralabs.pingogram.core.domain.repository.EmojiSearchRepository
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/**
 * A word typed after a ":" ([emojiQueryAt]): [text], the letters after the ":" at [start], up to the cursor at [end].
 */
internal data class EmojiQuery(
    val text: String,
    val start: Int,
    val end: Int,
)

/**
 * The ":" word that ends at [cursor] in [text]: a ":" at the start or after a space, then [MIN_EMOJI_QUERY] to
 * [MAX_EMOJI_QUERY] letters or digits of any script; null for anything else, a time (12:30), a link (https://), a
 * smiley (":)") or a word after a ":" without a space ("Note:").
 */
internal fun emojiQueryAt(
    text: CharSequence,
    cursor: Int,
): EmojiQuery? {
    if (cursor !in 0..text.length) return null
    var colon = cursor - 1
    while (colon >= 0 && text[colon].isLetterOrDigit() && cursor - colon <= MAX_EMOJI_QUERY) colon--
    val length = cursor - colon - 1
    val starts = colon >= 0 && text[colon] == ':' && (colon == 0 || text[colon - 1].isWhitespace())
    return if (starts && length in MIN_EMOJI_QUERY..MAX_EMOJI_QUERY) {
        EmojiQuery(text.substring(colon + 1, cursor), colon, cursor)
    } else {
        null
    }
}

/**
 * Emoji to suggest above the composer, a part of [EmojiPanelViewModel]: while a ":" word ends at the cursor
 * ([onTextChanged], [emojiQueryAt]), the emoji whose keywords begin with it in the keyboard's language and the
 * user's ([withKeyboardLanguage], [EmojiSearchRepository]), at most [MAX_EMOJI_SUGGESTIONS]. Asked [ASK_DELAY_MILLIS]
 * after the text settles, the keyboard's language read then rather than on each key, the newest word cancelling an
 * older request; the last ones stay while the next are asked for, so typing on does not make the row blink. None once
 * no ":" word is typed, or when the search fails.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class EmojiSuggestionState(
    private val repository: EmojiSearchRepository,
    private val keyboardLanguage: KeyboardLanguage,
) {
    private data class Search(
        val text: String,
        val languages: List<String>,
    )

    private val search = MutableStateFlow<Search?>(null)

    /** The emoji to suggest now; empty for none. */
    val emoji: Flow<ImmutableList<EmojiKeyword>> =
        search.flatMapLatest { search -> if (search == null) flowOf(NONE) else asked(search) }

    /** The composer's text changed to [text], the cursor at [cursor], typed in [languages] (IETF tags). */
    fun onTextChanged(
        text: String,
        cursor: Int,
        languages: List<String>,
    ) {
        search.value = emojiQueryAt(text, cursor)?.let { Search(it.text.lowercase(), languages) }
    }

    private fun asked(search: Search): Flow<ImmutableList<EmojiKeyword>> =
        flow {
            delay(ASK_DELAY_MILLIS)
            val languages = withKeyboardLanguage(keyboardLanguage.current(), search.languages)
            emit(
                repository
                    .searchEmojis(search.text, languages)
                    .getOrNull()
                    .orEmpty()
                    .take(MAX_EMOJI_SUGGESTIONS)
                    .toImmutableList(),
            )
        }

    private companion object {
        /** A short pause, so a word typed on quickly asks once. */
        const val ASK_DELAY_MILLIS = 150L
        val NONE: ImmutableList<EmojiKeyword> = persistentListOf()
    }
}

/** The fewest letters after a ":" that suggest emoji: one letter would match most of them. */
internal const val MIN_EMOJI_QUERY = 2

/** The most letters after a ":" that still suggest emoji: no keyword is longer. */
internal const val MAX_EMOJI_QUERY = 32

/** The most emoji suggested at once: a few screens of the row. */
internal const val MAX_EMOJI_SUGGESTIONS = 40
