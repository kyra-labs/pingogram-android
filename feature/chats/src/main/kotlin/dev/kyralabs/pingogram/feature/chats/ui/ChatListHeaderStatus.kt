package dev.kyralabs.pingogram.feature.chats.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import dev.kyralabs.pingogram.core.domain.model.ConnectionStatus
import dev.kyralabs.pingogram.core.ui.component.StateCrossfade
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.feature.chats.navigation.HeaderPage
import dev.kyralabs.pingogram.feature.chats.navigation.headerButtonTransform
import dev.kyralabs.pingogram.feature.chats.navigation.opensHeaderPage
import dev.kyralabs.pingogram.feature.chats.ui.catchup.CatchUpChip
import dev.kyralabs.pingogram.feature.chats.ui.focus.ChatListFocus
import dev.kyralabs.pingogram.feature.chats.ui.focus.FocusPillChip
import dev.kyralabs.pingogram.feature.chats.ui.snow.SnowText
import dev.kyralabs.pingogram.feature.chats.ui.snow.keepsSnowOff

/**
 * Under the title: on the [expanded] row the connection pill while not connected, else the status line while
 * something is unread, and below them the Focus pill while a profile is on ([focus]) and the shortcut [chips]; on the
 * collapsed row only the connection's state, in one line. [summary] is read here alone. While the collapsed bar hides
 * the expanded row ([expandedRowShows] false), the pill there keeps its place but its indicator stands still.
 */
@Composable
internal fun HeaderSubtitle(
    connection: ConnectionStatus,
    summary: () -> ChatListSummary,
    expanded: Boolean,
    expandedRowShows: Boolean = true,
    focus: ChatListFocus? = null,
    onCatchUp: () -> Unit = {},
    chips: @Composable () -> Unit = {},
) {
    val notConnected = connection != ConnectionStatus.Ready
    when {
        expanded -> {
            Column {
                // One slot for both, so the pill and the status line take each other's place, its size on the scheme.
                StateCrossfade(
                    targetState = notConnected,
                    modifier = Modifier.keepsSnowOff(SnowText.Status),
                    label = "headerSubtitle",
                ) { pill ->
                    if (pill) {
                        ConnectionPill(
                            connection,
                            animated = expandedRowShows,
                        )
                    } else {
                        StatusLine(summary(), onCatchUp)
                    }
                }
                if (focus != null) FocusPillSlot(focus)
                chips()
            }
        }

        notConnected -> {
            Text(
                text = stringResource(connection.labelRes()),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * The status line (owner decisions 2026-11-06, 2026-12-21): the main list's unread chats, "12 unread", in `primary`
 * and the emphasized weight, in `bodyMedium`; the mentions are on their chip ([HeaderShortcutChips]). Nothing while
 * nothing is unread. From five chats to catch up on, the Catch-up chip ([CatchUpChip], owner decision 2026-11-15)
 * follows it, [onCatchUp] opening Catch-up, which grows out of the chip ([headerButtonTransform]).
 */
@Composable
private fun StatusLine(
    summary: ChatListSummary,
    onCatchUp: () -> Unit,
) {
    if (!summary.hasStatus && !summary.offersCatchUp) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The chip keeps its size; the counts give way to it at large font scales.
        if (summary.hasStatus) StatusText(summary, Modifier.weight(1f, fill = false))
        if (summary.offersCatchUp) {
            CatchUpChip(
                summary.catchUpChats,
                opensHeaderPage(HeaderPage.CatchUp, onCatchUp),
                Modifier.headerButtonTransform(HeaderPage.CatchUp),
            )
        }
    }
}

@Composable
private fun StatusText(
    summary: ChatListSummary,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val emphasized = MaterialTheme.typography.bodyMediumEmphasized.fontWeight
    val text =
        remember(summary.unreadChats, resources, colors.primary, emphasized) {
            val count = summary.unreadChats
            buildAnnotatedString {
                withStyle(SpanStyle(color = colors.primary, fontWeight = emphasized)) {
                    append(resources.getQuantityString(R.plurals.chat_list_status_unread, count, count))
                }
            }
        }
    Text(
        text = text,
        modifier = modifier,
        color = colors.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/**
 * The Focus pill below the status line while a profile is on (`docs/DESIGN_SYSTEM.md` §13.13, board 31), growing in
 * and shrinking away on the scheme's springs; [focus]'s pill is read here alone.
 */
@Composable
private fun FocusPillSlot(focus: ChatListFocus) {
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = focus.pill(),
        modifier = Modifier.keepsSnowOff(SnowText.Focus),
        transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) using
                SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
        },
        label = "focusPill",
    ) { pill ->
        if (pill != null) {
            val density = LocalDensity.current
            FocusPillChip(
                pill,
                onOpen = focus.onOpen,
                modifier = Modifier.onSizeChanged { focus.pillHeight = with(density) { it.height.toDp() } },
            )
        }
    }
}

internal fun Modifier.longPressAction(
    onLongClick: (() -> Unit)?,
    haptics: HapticFeedback,
): Modifier {
    if (onLongClick == null) return this
    return pointerInput(onLongClick, haptics) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            if (currentEvent.buttons.isSecondaryPressed) {
                down.consume()
                onLongClick()
                consumeUntilUp()
            } else if (awaitLongPress(down)) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongClick()
                consumeUntilUp()
            }
        }
    }
}
