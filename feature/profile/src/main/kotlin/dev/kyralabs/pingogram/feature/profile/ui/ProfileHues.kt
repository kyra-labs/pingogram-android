package dev.kyralabs.pingogram.feature.profile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.sticker.rememberCustomEmojiRenderer
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/**
 * Which sender hue each of Telegram's profile colors is drawn in, by id ([ProfileHuesViewModel]); empty until TDLib
 * announced the colors, and in previews.
 */
internal val LocalProfileHues = compositionLocalOf<ImmutableMap<Int, Int>> { persistentMapOf() }

/** Gives [content]'s profile header the hue of each profile color, from [viewModel]. */
@Composable
internal fun ProvideProfileHues(
    viewModel: ProfileHuesViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val hueIndices by viewModel.hueIndices.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalProfileHues provides hueIndices, content = content)
}

/**
 * Gives [content] the profile [header]'s custom emoji, its emoji status and its background emoji each loaded once,
 * and the hue of each profile color ([ProvideProfileHues]).
 */
@Composable
internal fun ProvideProfileHeader(
    header: ProfileHeader?,
    content: @Composable () -> Unit,
) {
    val emojiStatus: EmojiStatusViewModel = hiltViewModel()
    LaunchedEffect(header?.emojiStatusId) { header?.emojiStatusId?.let(emojiStatus::show) }
    LaunchedEffect(header?.backgroundEmojiId) { header?.backgroundEmojiId?.let(emojiStatus::show) }
    ProvideProfileHues {
        CompositionLocalProvider(
            LocalCustomEmoji provides rememberCustomEmojiRenderer(emojiStatus.customEmoji),
            content = content,
        )
    }
}
