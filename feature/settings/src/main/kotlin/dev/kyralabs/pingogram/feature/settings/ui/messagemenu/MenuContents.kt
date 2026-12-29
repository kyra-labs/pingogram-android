package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import dev.kyralabs.pingogram.core.domain.model.MessageMenuItem
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick

/**
 * What the menus of the drawn phones have ([MenuSample]): their [reactions], and "More" ([more]) with one action less
 * above it, however many are switched off.
 */
@Stable
internal class MenuContents(
    val reactions: MenuPartDemo,
    val more: MenuPartDemo,
)

/** The contents while [switchedOff] is; each part comes and goes as a page's demos move ([PlayOnPick]). */
@Composable
internal fun rememberMenuContents(switchedOff: Set<MessageMenuItem>): MenuContents {
    val motion = MaterialTheme.motionScheme
    val hasReactions = MessageMenuItem.Reactions !in switchedOff
    val hasMore = switchedOff.any { it != MessageMenuItem.Reactions }
    val contents =
        remember(motion) { MenuContents(MenuPartDemo(hasReactions, motion), MenuPartDemo(hasMore, motion)) }
    PlayOnPick(contents.reactions, hasReactions)
    PlayOnPick(contents.more, hasMore)
    return contents
}
