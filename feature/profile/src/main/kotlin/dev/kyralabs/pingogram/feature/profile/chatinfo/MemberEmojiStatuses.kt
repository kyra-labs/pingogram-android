package dev.kyralabs.pingogram.feature.profile.chatinfo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.kyralabs.pingogram.core.ui.sticker.LocalCustomEmoji
import dev.kyralabs.pingogram.core.ui.sticker.rememberCustomEmojiRenderer
import dev.kyralabs.pingogram.feature.profile.ui.EmojiStatusViewModel

/**
 * Draws [content] with the custom emoji renderer of the emoji statuses [members]' rows show, loading them in one batch
 * whenever the set of them changes: a member changing otherwise (going online, a new page's rows) loads nothing new.
 */
@Composable
internal fun MemberEmojiStatuses(
    members: List<MemberItem>?,
    viewModel: EmojiStatusViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val ids =
        remember(members) {
            members.orEmpty().mapNotNullTo(HashSet()) { member -> member.emojiStatusId.takeIf { it != 0L } }
        }
    LaunchedEffect(viewModel, ids) { viewModel.show(ids) }
    CompositionLocalProvider(LocalCustomEmoji provides rememberCustomEmojiRenderer(viewModel.customEmoji), content)
}
