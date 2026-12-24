package dev.kyralabs.pingogram.core.ui.wallpaper

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.domain.model.AccountWallpapers
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaperOverride
import dev.kyralabs.pingogram.core.domain.model.Wallpaper
import dev.kyralabs.pingogram.core.domain.repository.WallpaperRepository
import dev.kyralabs.pingogram.core.domain.repository.WallpaperSeedRepository
import dev.kyralabs.pingogram.core.ui.theme.LocalThemeSettings
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Each chat's [ConversationWallpaper], from the account's wallpapers, the chats' own and the photos' kept [seeds]: for
 * the conversation, and for the pages of every feature that take its colors ([ChatColorsTheme]). The app provides it
 * ([LocalChatWallpapers]). [repository] is asked for again each time, as it is the account's in use then, and so is
 * [myUserId], the user's own id, whose profile keeps the app's colors ([PersonColorsTheme]).
 */
@Stable
class ChatWallpapers(
    private val repository: () -> WallpaperRepository,
    private val seeds: WallpaperSeedRepository,
    internal val myUserId: () -> StateFlow<Long?>,
) {
    /** Chat [chatId]'s as known at once, for a first frame in its colors: its own wallpaper too, and the seeds read. */
    fun known(chatId: Long): ConversationWallpaper {
        val wallpapers = repository()
        val account = wallpapers.defaults.value
        val own = wallpapers.knownChatWallpaper(chatId)
        val known = seeds.knownSeeds()
        val shown = photoIds(account, own).mapNotNull { id -> known[id]?.let { id to it } }
        return ConversationWallpaper(account, own, seeds = shown.toMap().toImmutableMap())
    }

    /** Chat [chatId]'s, then every change. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun wallpaper(chatId: Long): Flow<ConversationWallpaper> {
        val wallpapers = repository()
        return combine(wallpapers.defaults, wallpapers.chatWallpaper(chatId), ::Pair).flatMapLatest { (account, own) ->
            keptSeeds(photoIds(account, own)).map { ConversationWallpaper(account, own, seeds = it) }
        }
    }

    /** Keeps the [seed] found for photo [wallpaperId]; if it cannot be kept, it is found again next time. */
    suspend fun keepSeed(
        wallpaperId: Long,
        seed: Int,
    ) {
        seeds.setSeed(wallpaperId, seed)
    }

    /** The kept seeds of photos [ids], without those not found yet. */
    private fun keptSeeds(ids: List<Long>): Flow<ImmutableMap<Long, Int>> =
        if (ids.isEmpty()) {
            flowOf(persistentMapOf())
        } else {
            combine(ids.map { id -> seeds.seed(id).map { id to it } }) { kept ->
                kept.mapNotNull { (id, seed) -> seed?.let { id to it } }.toMap().toImmutableMap()
            }
        }

    /** The photos a conversation may show: the account's for either theme, and its own. */
    private fun photoIds(
        account: AccountWallpapers,
        own: ChatWallpaperOverride?,
    ): List<Long> =
        listOf(account.light, account.dark, own?.wallpaper).filterIsInstance<Wallpaper.Photo>().map { it.id }.distinct()
}

/** The app's [ChatWallpapers]; null in previews and tests, where every chat keeps the app's colors. */
val LocalChatWallpapers = staticCompositionLocalOf<ChatWallpapers?> { null }

/**
 * Chat [chatId]'s wallpaper, right from the first frame ([ChatWallpapers.known]), dimmed as Chat appearance says where
 * it is the account's.
 */
@Composable
fun rememberConversationWallpaper(chatId: Long): ConversationWallpaper {
    val wallpapers = LocalChatWallpapers.current ?: return NoWallpaper
    val dimming = LocalThemeSettings.current.chat.wallpaperDimming
    // Keyed: a chat shown in another's place starts with its own wallpaper, never with the other's.
    return key(wallpapers, chatId) {
        val known = remember { wallpapers.known(chatId) }
        val wallpaper = remember { wallpapers.wallpaper(chatId) }.collectAsStateWithLifecycle(known).value
        remember(wallpaper, dimming) { wallpaper.copy(accountDimming = dimming) }
    }
}

/**
 * What person [userId]'s pages take their colors from: the wallpaper of the private chat with them, whose id is theirs.
 * None on the user's own pages, though Saved Messages has their id too, nor until TDLib has told which id that is.
 */
@Composable
internal fun rememberPersonWallpaper(userId: Long): ConversationWallpaper {
    val wallpapers = LocalChatWallpapers.current ?: return NoWallpaper
    val myUserId by remember(wallpapers) { wallpapers.myUserId() }.collectAsStateWithLifecycle()
    return when (myUserId) {
        null -> NoWallpaper
        userId -> NeverWallpaper
        else -> rememberConversationWallpaper(userId)
    }
}

private val NoWallpaper = ConversationWallpaper()

/** [NoWallpaper] where none will come: nothing waits for its colors. */
private val NeverWallpaper = ConversationWallpaper(AccountWallpapers(isLightKnown = true, isDarkKnown = true))
