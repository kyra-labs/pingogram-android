package dev.kyralabs.pingogram.core.domain.repository

import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.EmojiGroup
import dev.kyralabs.pingogram.core.domain.model.EmojiKeyword
import kotlinx.coroutines.flow.Flow

/**
 * The emoji of the composer's emoji panel (`REQUIREMENTS.md` FR-C5): Unicode's emoji, bundled with the app, without
 * those the device's fonts cannot draw. Read once per process, off the main thread.
 */
interface EmojiCatalogRepository {
    /** Every emoji the device can show, by Unicode's groups; never fails (a group may be empty). */
    suspend fun catalog(): List<EmojiGroup>
}

/**
 * The emoji the user picked last in the emoji panel (`REQUIREMENTS.md` FR-C5), kept on this device across logouts like
 * the Appearance settings, as a keyboard keeps them.
 */
interface RecentEmojiRepository {
    /** The recent emoji, the latest first, at most [MAX_RECENT_EMOJI]; then every change. Never fails: empty then. */
    val recentEmoji: Flow<List<String>>

    /**
     * Puts [emoji] first among the recent ones (moving it if it was there already), dropping the oldest beyond
     * [MAX_RECENT_EMOJI]. Fails with `DomainError.Unknown` if it cannot be saved (a full disk).
     */
    suspend fun addRecent(emoji: String): Outcome<Unit>
}

/** How many recent emoji the panel keeps: about four rows of a phone's panel. */
const val MAX_RECENT_EMOJI = 32

/**
 * Emoji by keyword, for the composer's suggestions after a ":" (`REQUIREMENTS.md` FR-C5), from the keyword lists
 * Telegram keeps for each language, which TDLib downloads once and then reads from its database.
 */
interface EmojiSearchRepository {
    /**
     * The emoji with a keyword that begins with [text] in the user's [languages] (IETF tags, the preferred first; may
     * be empty): those whose keyword is [text] itself first, then by the keyword's length, each emoji once. Fails as
     * TDLib's request does (no network the first time a language's list is needed).
     */
    suspend fun searchEmojis(
        text: String,
        languages: List<String>,
    ): Outcome<List<EmojiKeyword>>
}
