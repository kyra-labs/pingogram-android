package dev.kyralabs.pingogram.feature.settings.ui.swipereply

import androidx.annotation.StringRes
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.model.SwipeToReplyDirection
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.chatlist.SwipeSide
import dev.kyralabs.pingogram.feature.settings.ui.chatlist.titleRes

/**
 * The choice's name in a layout in [direction], where a swipe toward the end goes right or left; also the summary of
 * the row that opens the page.
 */
@StringRes
internal fun SwipeToReplyDirection.nameRes(direction: LayoutDirection): Int =
    when (this) {
        SwipeToReplyDirection.TowardEnd -> SwipeSide.End.titleRes(direction)
        SwipeToReplyDirection.TowardStart -> SwipeSide.Start.titleRes(direction)
        SwipeToReplyDirection.Off -> R.string.settings_swipe_to_reply_off
    }
