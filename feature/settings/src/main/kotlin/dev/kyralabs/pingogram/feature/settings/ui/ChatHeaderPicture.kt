package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import dev.kyralabs.pingogram.core.domain.model.ChatHeaderStyle
import dev.kyralabs.pingogram.core.ui.component.AvatarShape
import dev.kyralabs.pingogram.core.ui.component.toShape
import dev.kyralabs.pingogram.core.ui.theme.PingogramColors
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.feature.settings.ui.demo.WideChoicePicture
import dev.kyralabs.pingogram.feature.settings.ui.demo.drawBlock
import dev.kyralabs.pingogram.feature.settings.ui.demo.drawDisc
import dev.kyralabs.pingogram.feature.settings.ui.demo.leftOf
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The picture "Chat header" is chosen by (`docs/DESIGN_SYSTEM.md` §13.5): a group's conversation, nobody's, under its
 * top bar in [style], with the group's avatar and name at the start, or with the people who wrote last over the name.
 */
@Composable
internal fun ChatHeaderPicture(
    style: ChatHeaderStyle,
    chosen: () -> Float,
) {
    val colors = MaterialTheme.colorScheme
    val bubbles = MaterialTheme.pingogramColors
    val group = AvatarShape.Group.toShape()
    val back = painterResource(UiR.drawable.ic_arrow_back)
    val more = painterResource(UiR.drawable.ic_more_vert)
    WideChoicePicture(ASPECT_RATIO, chosen) {
        val bar = if (style == ChatHeaderStyle.Detailed) DETAILED_BAR else COMPACT_BAR
        drawRect(colors.surfaceContainer)
        drawMessages(colors, bubbles, top = bar)
        val buttons = (bar - BUTTON) / 2
        drawButton(back, colors, start = 0.05f, top = buttons)
        drawButton(more, colors, start = 0.95f - BUTTON, top = buttons)
        when (style) {
            ChatHeaderStyle.Compact -> {
                drawAvatar(group, start = 0.23f, top = (bar - AVATAR) / 2)
                drawBlock(colors.onSurface, start = 0.46f, top = 0.09f, width = 0.28f)
                drawBlock(colors.onSurfaceVariant, start = 0.46f, top = 0.17f, width = 0.18f)
            }

            ChatHeaderStyle.Detailed -> {
                drawPeople(ring = colors.surfaceContainer)
                drawBlock(colors.onSurface, start = 0.34f, top = 0.32f, width = 0.32f)
                drawBlock(colors.onSurfaceVariant, start = 0.39f, top = 0.41f, width = 0.22f)
            }
        }
    }
}

/** The sheet under the bar, longer than what shows of it, and the messages on it, theirs and the user's in turn. */
private fun DrawScope.drawMessages(
    colors: ColorScheme,
    bubbles: PingogramColors,
    top: Float,
) {
    drawBlock(colors.surface, start = 0f, top = top, width = 1f, height = 1f, corner = 0.1f)
    repeat(MESSAGES) { index ->
        val place = top + SHEET_MARGIN + index * MESSAGE_STEP
        if (index % 2 == 0) {
            drawBlock(bubbles.incomingBubble.container, start = 0.07f, top = place, width = 0.55f, height = BUBBLE)
        } else {
            drawBlock(bubbles.outgoingBubble.container, start = 0.5f, top = place, width = 0.43f, height = BUBBLE)
        }
    }
}

/** One of the bar's buttons; its [icon] turns with the layout where the app's does. */
private fun DrawScope.drawButton(
    icon: Painter,
    colors: ColorScheme,
    start: Float,
    top: Float,
) {
    drawDisc(colors.secondaryContainer, start, top, BUTTON)
    val margin = (BUTTON - BUTTON_ICON) / 2
    val side = size.width * BUTTON_ICON
    translate(leftOf(start + margin, BUTTON_ICON), size.width * (top + margin)) {
        with(icon) { draw(Size(side, side), colorFilter = ColorFilter.tint(colors.onSecondaryContainer)) }
    }
}

/** The group's avatar, in the [shape] of groups. */
private fun DrawScope.drawAvatar(
    shape: Shape,
    start: Float,
    top: Float,
) = translate(leftOf(start, AVATAR), size.width * top) {
    val side = size.width * AVATAR
    drawOutline(shape.createOutline(Size(side, side), layoutDirection, this), VividAvatarPalette.of(GROUP_ID).container)
}

/** The three people who wrote last, each over a third of the one before, in a [ring] of the bar's color. */
private fun DrawScope.drawPeople(ring: Color) =
    PeopleIds.forEachIndexed { index, id ->
        val start = PEOPLE_START + index * PERSON_STEP
        drawDisc(ring, start = start - RING, top = PEOPLE_TOP - RING, diameter = PERSON + RING * 2)
        drawDisc(VividAvatarPalette.of(id).container, start = start, top = PEOPLE_TOP, diameter = PERSON)
    }

/** Ids whose avatars are lilac, gold and blue, the group's blue. */
private val PeopleIds = listOf(4L, 5L, 3L)
private const val GROUP_ID = 3L

/** The picture's width to its height, and its parts as fractions of its width. */
private const val ASPECT_RATIO = 0.97f
private const val COMPACT_BAR = 0.31f
private const val DETAILED_BAR = 0.52f
private const val BUTTON = 0.14f
private const val BUTTON_ICON = 0.09f
private const val AVATAR = 0.18f
private const val PEOPLE_START = 0.31f
private const val PEOPLE_TOP = 0.09f
private const val PERSON = 0.16f
private const val PERSON_STEP = PERSON * 2 / 3
private const val RING = 0.015f
private const val MESSAGES = 4
private const val SHEET_MARGIN = 0.08f
private const val MESSAGE_STEP = 0.18f
private const val BUBBLE = 0.13f
