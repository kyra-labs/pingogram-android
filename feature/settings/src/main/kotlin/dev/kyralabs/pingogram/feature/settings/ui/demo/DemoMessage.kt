package dev.kyralabs.pingogram.feature.settings.ui.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * A message as a drawing, bars for its text in the user's bubble if [outgoing], others' beside their sender's avatar;
 * [drawOver] draws on the bubble.
 */
@Composable
internal fun DemoMessage(
    outgoing: Boolean,
    modifier: Modifier = Modifier,
    drawOver: DrawScope.() -> Unit = {},
) {
    val spacing = MaterialTheme.spacing
    val sizes = MaterialTheme.sizes
    val colors = with(MaterialTheme.pingogramColors) { if (outgoing) outgoingBubble else incomingBubble }
    val shape = MaterialTheme.chatStyle.bubbleShapes.of(outgoing, joinsPrevious = false, joinsNext = false)
    Row(
        modifier = modifier.fillMaxWidth(MESSAGE_WIDTH),
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!outgoing) {
            val avatar = VividAvatarPalette.of(AVATAR_ID).container
            Box(Modifier.size(sizes.avatarExtraSmall).background(avatar, CircleShape))
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .background(colors.container, shape)
                    .drawWithContent {
                        drawContent()
                        drawOver()
                    }.padding(horizontal = spacing.large, vertical = spacing.medium),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            DemoLine(1f, colors.content)
            DemoLine(SHORT_LINE, colors.content)
        }
    }
}

/** Whose avatar color the sender has: any id does. */
private const val AVATAR_ID = 4L
private const val MESSAGE_WIDTH = 0.6f
private const val SHORT_LINE = 0.6f
