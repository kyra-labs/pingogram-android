package dev.kyralabs.pingogram.feature.settings.ui.chatlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoBadge
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoFrame
import dev.kyralabs.pingogram.feature.settings.ui.demo.DemoLine
import dev.kyralabs.pingogram.feature.settings.ui.demo.PlayOnPick
import dev.kyralabs.pingogram.feature.settings.ui.demo.SwitchDemo
import kotlin.math.roundToInt

/**
 * What "Compact chat list" does (`docs/DESIGN_SYSTEM.md` §6, "Chat list row"): a drawn chat list with room for three
 * chats of two lines, or, while [compact], for four of one line. Turned on, the rows shrink and each message moves
 * beside its chat's name.
 */
@Composable
internal fun CompactListDemo(
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    val demo = remember(motion) { SwitchDemo(compact, motion.defaultSpatialSpec()) }
    PlayOnPick(demo, compact)
    val compactRow = MaterialTheme.sizes.avatarExtraSmall + MaterialTheme.spacing.small * 2
    DemoFrame(modifier) {
        Layout(content = { DemoChats.forEach { ListedChat(it, demo) } }) { rows, constraints ->
            val height = compactRow.roundToPx() * rows.size
            val rowHeight = lerp(height / (rows.size - 1f), height / rows.size.toFloat(), demo.shown)
            val row = Constraints.fixed(constraints.maxWidth, rowHeight.roundToInt())
            val placeables = rows.map { it.measure(row) }
            // The last chat waits below the edge until the others make room.
            layout(constraints.maxWidth, height) {
                placeables.forEachIndexed { index, chat -> chat.placeRelative(0, (rowHeight * index).roundToInt()) }
            }
        }
    }
}

/** A [chat] of the list: on two lines, or as far as the [demo] is on, on one, its avatar smaller. */
@Composable
private fun ListedChat(
    chat: DemoChat,
    demo: SwitchDemo,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val sizes = MaterialTheme.sizes
    Layout(
        content = {
            Box(Modifier.background(VividAvatarPalette.of(chat.avatarId).container, CircleShape))
            DemoLine(1f, colors.onSurfaceVariant)
            DemoLine(1f, colors.outline)
            if (chat.unread > 0) DemoBadge(chat.unread)
        },
    ) { measurables, constraints ->
        val gap = spacing.medium.roundToPx()
        val between = spacing.small.roundToPx()
        val badge = measurables.getOrNull(BADGE)?.measure(Constraints())
        val avatarSize = lerp(sizes.avatarSmall.roundToPx(), sizes.avatarExtraSmall.roundToPx(), demo.shown)
        val avatar = measurables[AVATAR].measure(Constraints.fixed(avatarSize, avatarSize))
        val start = gap + avatarSize + gap
        val room = constraints.maxWidth - start - gap - (badge?.let { it.width + gap } ?: 0)

        // The message first goes clear of the name, then up beside it, so the bars never cross.
        val aside = (demo.shown * 2).coerceIn(0f, 1f)
        val beside = (demo.shown * 2 - 1).coerceAtLeast(0f)
        val nameWidth = (room * chat.name).roundToInt()
        val messageStart = lerp(0, nameWidth + between, aside)
        val messageWidth = lerp((room * chat.message).roundToInt(), room - nameWidth - between, aside)
        val name = measurables[NAME].measure(Constraints.fixedWidth(nameWidth))
        val message = measurables[MESSAGE].measure(Constraints.fixedWidth(messageWidth))

        val height = constraints.maxHeight
        layout(constraints.maxWidth, height) {
            avatar.placeRelative(gap, (height - avatar.height) / 2)
            val oneLine = (height - name.height) / 2
            val apart = (name.height + between) / 2
            name.placeRelative(start, lerp(oneLine - apart, oneLine, beside))
            message.placeRelative(start + messageStart, lerp(oneLine + apart, oneLine, beside))
            badge?.run { placeRelative(constraints.maxWidth - gap - width, (constraints.maxHeight - this.height) / 2) }
        }
    }
}

/** A drawn chat: whose color its avatar has, and how much of the row its [name] and [message] take. */
private class DemoChat(
    val avatarId: Long,
    val name: Float,
    val message: Float,
    val unread: Int = 0,
)

private val DemoChats =
    listOf(
        DemoChat(avatarId = 4, name = 0.38f, message = 0.62f),
        DemoChat(avatarId = 3, name = 0.32f, message = 0.72f, unread = 3),
        DemoChat(avatarId = 5, name = 0.42f, message = 0.6f),
        DemoChat(avatarId = 2, name = 0.35f, message = 0.66f),
    )

private const val AVATAR = 0
private const val NAME = 1
private const val MESSAGE = 2
private const val BADGE = 3
