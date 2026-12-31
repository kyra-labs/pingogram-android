package dev.kyralabs.pingogram.feature.chat.ui.effect

import androidx.compose.runtime.Immutable
import dev.kyralabs.pingogram.core.domain.model.Sticker

/** One effect over the big emoji [over], from the user's own tap ([isOwn]) or the other person's: [sticker], once. */
@Immutable
internal data class EmojiEffect(
    val id: Int,
    val over: BigEmoji,
    val sticker: Sticker,
    val isOwn: Boolean,
) {
    /** The user's own heart: it starts with a heartbeat. */
    val isBeatingHeart: Boolean get() = isOwn && over.isHeart
}
