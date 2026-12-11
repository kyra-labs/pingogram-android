package dev.kyralabs.pingogram.feature.chat.ui.preview

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import dev.kyralabs.pingogram.core.domain.model.ChatAppearance
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.ui.preview.PingogramAmoledPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.theme.SenderHues
import dev.kyralabs.pingogram.feature.chat.ui.ChatContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.ChatScreen
import dev.kyralabs.pingogram.feature.chat.ui.content.PreviewImages
import kotlinx.collections.immutable.toImmutableList

/** Appearance's three "Group bubbles" (`docs/DESIGN_SYSTEM.md` §13.6), for the previews. */
private class GroupBubblesOptions : PreviewParameterProvider<GroupBubbles> {
    override val values = GroupBubbles.entries.asSequence()
}

/** The group with pins, its incoming bubbles and their reply quotes in their senders' hues. */
private val huedGroup =
    PinnedPreviewData.groupWithPins.let { state ->
        val content = state.content as ChatContent.Content
        state.copy(
            content =
                content.copy(
                    items =
                        content.items
                            .map { item ->
                                if (item !is ChatItem.Bubble || item.isOutgoing) return@map item
                                val reply = item.reply
                                item.copy(
                                    senderHue = SenderHues.indexOf(-1, item.senderId),
                                    reply = reply?.copy(senderHue = SenderHues.indexOf(-1, reply.senderId ?: 0)),
                                )
                            }.toImmutableList(),
                ),
        )
    }

/** A group's conversation in each of the three, in light, dark and AMOLED black. */
@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL)
@PingogramAmoledPreview
@Composable
private fun GroupBubblesPreview(
    @PreviewParameter(GroupBubblesOptions::class) groupBubbles: GroupBubbles,
) {
    PingogramPreview(chat = ChatAppearance(groupBubbles = groupBubbles)) {
        PreviewImages { ChatScreen(state = huedGroup, onEvent = {}, onBack = {}) }
    }
}
