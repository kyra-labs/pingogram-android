package dev.kyralabs.pingogram.core.ui.sticker

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorProducer
import dev.kyralabs.pingogram.core.ui.theme.sizes

/**
 * A user's emoji status after their name: the picture of custom emoji [emojiStatusId], an inline icon's size beside a
 * one-line name, the avatar's smallest where [large] (the profile's expanded title); single-color ones in [color], the
 * content color without it. Nothing without a status (0) or a custom emoji renderer ([LocalCustomEmoji]; previews).
 * The profile, the chat list, the conversation's top bar and member lists draw it alike: an animated one plays twice
 * where it comes on screen, then rests on its first frame. Decorative: the name says who.
 */
@Composable
fun EmojiStatus(
    emojiStatusId: Long,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    color: ColorProducer? = null,
) {
    val renderer = LocalCustomEmoji.current ?: return
    if (emojiStatusId == 0L) return
    val contentColor = LocalContentColor.current
    val contentTint = remember(contentColor) { ColorProducer { contentColor } }
    CustomEmojiImage(
        renderer = renderer,
        customEmojiId = emojiStatusId,
        tint = color ?: contentTint,
        modifier = modifier.size(if (large) MaterialTheme.sizes.avatarExtraSmall else MaterialTheme.sizes.inlineIcon),
        playsTwice = true,
    )
}
