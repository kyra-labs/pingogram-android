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
 * Draws [content] with the custom emoji renderer of the emoji statuses [members]' rows show, loading them
 * ([LoadMemberEmojiStatuses]): for the members page, which has no profile header to provide the renderer.
 */
@Composable
internal fun MemberEmojiStatuses(
    members: List<MemberItem>?,
    viewModel: EmojiStatusViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    LoadMemberEmojiStatuses(members, viewModel)
    CompositionLocalProvider(LocalCustomEmoji provides rememberCustomEmojiRenderer(viewModel.customEmoji), content)
}

/**
 * Loads the emoji statuses [members]' rows show, in one batch whenever the set of them changes: a member changing
 * otherwise (going online, a new page's rows) loads nothing new. The info page's header provides their renderer.
 */
@Composable
internal fun LoadMemberEmojiStatuses(
    members: List<MemberItem>?,
    viewModel: EmojiStatusViewModel = hiltViewModel(),
) {
    val ids =
        remember(members) {
            members.orEmpty().mapNotNullTo(HashSet()) { member -> member.emojiStatusId.takeIf { it != 0L } }
        }
    LaunchedEffect(viewModel, ids) { viewModel.show(ids) }
}
