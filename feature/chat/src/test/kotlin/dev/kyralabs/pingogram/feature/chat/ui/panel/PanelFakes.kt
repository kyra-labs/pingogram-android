package dev.kyralabs.pingogram.feature.chat.ui.panel

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.EmojiGroup
import dev.kyralabs.pingogram.core.domain.model.EmojiKeyword
import dev.kyralabs.pingogram.core.domain.model.FileRef
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.model.StickerFormat
import dev.kyralabs.pingogram.core.domain.model.StickerSetSummary
import dev.kyralabs.pingogram.core.domain.repository.EmojiCatalogRepository
import dev.kyralabs.pingogram.core.domain.repository.EmojiSearchRepository
import dev.kyralabs.pingogram.core.domain.repository.RecentEmojiRepository
import dev.kyralabs.pingogram.core.domain.repository.SavedGifRepository
import dev.kyralabs.pingogram.core.domain.repository.StickerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** A sticker of set [setId] with file [fileId]. */
internal fun sticker(
    fileId: Int,
    setId: Long = 0,
    emoji: String = "🦆",
) = Sticker(
    setId = setId,
    width = 512,
    height = 512,
    emoji = emoji,
    format = StickerFormat.Tgs,
    thumbnail = null,
    file = FileRef(fileId, 20_000),
)

internal class FakeEmojiCatalogRepository(
    var groups: List<EmojiGroup> = emptyList(),
) : EmojiCatalogRepository {
    var reads = 0

    override suspend fun catalog(): List<EmojiGroup> {
        reads++
        return groups
    }
}

internal class FakeRecentEmojiRepository : RecentEmojiRepository {
    override val recentEmoji = MutableStateFlow<List<String>>(emptyList())
    val added = mutableListOf<String>()

    override suspend fun addRecent(emoji: String): Outcome<Unit> {
        added += emoji
        recentEmoji.value = listOf(emoji) + (recentEmoji.value - emoji)
        return Outcome.Success(Unit)
    }
}

/**
 * Sticker lists as state flows the test sets, as TDLib's updates would change them, and set contents by id
 * ([setContents]; a missing id fails).
 */
internal class FakeStickerRepository : StickerRepository {
    val sets = MutableStateFlow<Outcome<List<StickerSetSummary>>>(Outcome.Success(emptyList()))
    val favorites = MutableStateFlow<Outcome<List<Sticker>>>(Outcome.Success(emptyList()))
    val recent = MutableStateFlow<Outcome<List<Sticker>>>(Outcome.Success(emptyList()))
    val setContents = mutableMapOf<Long, Outcome<List<Sticker>>>()

    /** Every set asked for, in order. */
    val setRequests = mutableListOf<Long>()
    var installedSetsCollections = 0

    override fun installedSets(): Flow<Outcome<List<StickerSetSummary>>> {
        installedSetsCollections++
        return sets
    }

    override fun recentStickers(): Flow<Outcome<List<Sticker>>> = recent

    override fun favoriteStickers(): Flow<Outcome<List<Sticker>>> = favorites

    override suspend fun stickerSet(setId: Long): Outcome<List<Sticker>> {
        setRequests += setId
        return setContents[setId] ?: Outcome.Failure(DomainError.NotFound)
    }

    /** The stickers each emoji has, from the user's sets and from Telegram's ([publicForEmoji]). */
    val forEmoji = mutableMapOf<String, List<Sticker>>()
    val publicForEmoji = mutableMapOf<String, List<Sticker>>()

    /** Every emoji asked for, with whether all sets were. */
    val emojiRequests = mutableListOf<Pair<String, Boolean>>()

    override suspend fun stickersForEmoji(
        emoji: String,
        chatId: Long,
        allSets: Boolean,
    ): Outcome<List<Sticker>> {
        emojiRequests += emoji to allSets
        val mine = forEmoji[emoji].orEmpty()
        return Outcome.Success(if (allSets) mine + publicForEmoji[emoji].orEmpty() else mine)
    }
}

/**
 * Saved GIFs as tests set them ([saved], none at first; [onSaved] for a failure), the GIF search bot's username
 * ([searchBot], "gif"), and the GIFs removed.
 */
internal class FakeSavedGifRepository : SavedGifRepository {
    val saved = MutableStateFlow<List<Animation>>(emptyList())
    var onSaved: Outcome<List<Animation>>? = null
    var searchBot: String? = "gif"
    val removed = mutableListOf<Animation>()

    override fun savedGifs(): Flow<Outcome<List<Animation>>> =
        onSaved?.let { failure -> flowOf(failure) } ?: saved.map { Outcome.Success(it) }

    override suspend fun removeSaved(gif: Animation): Outcome<Unit> {
        removed += gif
        saved.value -= gif
        return Outcome.Success(Unit)
    }

    override suspend fun searchBotUsername(): Outcome<String?> = Outcome.Success(searchBot)
}

/** A GIF whose file is [fileId]. */
internal fun gif(fileId: Int) =
    Animation(2, 320, 240, "video/mp4", minithumbnail = null, thumbnail = null, file = FileRef(fileId, 100))

/**
 * Emoji by keyword as tests set them ([found], by the text asked; a failure for a text not in it), and the searches
 * made.
 */
internal class FakeEmojiSearchRepository : EmojiSearchRepository {
    val found = mutableMapOf<String, List<EmojiKeyword>>()
    val searches = mutableListOf<Pair<String, List<String>>>()

    override suspend fun searchEmojis(
        text: String,
        languages: List<String>,
    ): Outcome<List<EmojiKeyword>> {
        searches += text to languages
        return found[text]?.let { Outcome.Success(it) } ?: Outcome.Failure(DomainError.Network)
    }
}

/** The keyboard's language as tests set it ([language]; null: the keyboard does not say), and how often it was read. */
internal class FakeKeyboardLanguage(
    var language: String? = null,
) : KeyboardLanguage {
    var reads = 0

    override suspend fun current(): String? {
        reads++
        return language
    }
}
