package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.kyralabs.pingogram.core.domain.model.GroupBubbles
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.SenderHues
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.senderNameColor
import dev.kyralabs.pingogram.feature.settings.ui.demo.WideChoicePicture
import dev.kyralabs.pingogram.feature.settings.ui.demo.drawBlock
import dev.kyralabs.pingogram.feature.settings.ui.demo.drawDisc

/**
 * The picture "Group bubbles" is chosen by (`docs/DESIGN_SYSTEM.md` §13.6): two people's messages in a group, nobody's,
 * in the colors a conversation gives them with [bubbles].
 */
@Composable
internal fun GroupBubblesPicture(
    bubbles: GroupBubbles,
    chosen: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val messages = SenderIds.map { sampleMessage(it, bubbles) }
    WideChoicePicture(ASPECT_RATIO, chosen) {
        drawRect(colors.surface)
        messages.forEachIndexed { index, message -> drawMessage(message, top = 0.12f + index * 0.54f) }
    }
}

/** What a sender's message is drawn with; its name is above it instead of inside if [nameAbove]. */
private class SampleMessage(
    val avatar: Color,
    val name: Color,
    val bubble: BubbleColors,
    val nameAbove: Boolean,
)

/** The message of [senderId], colored as the conversation does with [bubbles]. */
@Composable
private fun sampleMessage(
    senderId: Long,
    bubbles: GroupBubbles,
): SampleMessage {
    val theme = MaterialTheme.pingogramColors
    val hue = theme.senderHues[SenderHues.indexOf(accentColorId = NO_ACCENT, id = senderId)]
    return SampleMessage(
        avatar = VividAvatarPalette.of(senderId).container,
        name = if (bubbles.hasHues) hue.ink else MaterialTheme.colorScheme.senderNameColor(senderId),
        bubble =
            when (bubbles) {
                GroupBubbles.Default -> theme.incomingBubble
                GroupBubbles.Tinted -> hue.tinted
                GroupBubbles.Vibrant -> hue.vivid
            },
        nameAbove = bubbles.isVibrant,
    )
}

/** The [message] with its avatar beside its last line, as tall with the name above the bubble as with it inside. */
private fun DrawScope.drawMessage(
    message: SampleMessage,
    top: Float,
) {
    val above = if (message.nameAbove) NAME_ABOVE else 0f
    val height = MESSAGE - above
    val bubble = message.bubble
    val name = if (message.nameAbove) top else top + NAME_INSIDE
    drawDisc(message.avatar, start = 0.07f, top = top + MESSAGE - AVATAR, diameter = AVATAR)
    drawBlock(bubble.container, start = 0.27f, top = top + above, width = 0.66f, height = height, corner = 0.1f)
    drawBlock(message.name, start = 0.34f, top = name, width = 0.22f)
    drawBlock(bubble.content, start = 0.34f, top = top + 0.2f, width = 0.5f)
    drawBlock(bubble.content, start = 0.34f, top = top + 0.31f, width = 0.34f)
}

/** Ids whose avatars are lilac and gold, and whose hues are pink and gold. */
private val SenderIds = listOf(46L, 47L)

/** Telegram's accent color of someone without one: their id picks their hue. */
private const val NO_ACCENT = -1

/** The picture's width to its height, and its parts as fractions of its width. */
private const val ASPECT_RATIO = 0.77f
private const val MESSAGE = 0.46f
private const val AVATAR = 0.15f
private const val NAME_ABOVE = 0.1f
private const val NAME_INSIDE = 0.08f
