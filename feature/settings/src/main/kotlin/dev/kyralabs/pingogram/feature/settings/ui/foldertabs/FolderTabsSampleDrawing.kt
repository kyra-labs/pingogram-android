package dev.kyralabs.pingogram.feature.settings.ui.foldertabs

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import dev.kyralabs.pingogram.core.ui.theme.PingogramSizes
import dev.kyralabs.pingogram.core.ui.theme.PingogramSpacing
import dev.kyralabs.pingogram.core.ui.theme.VividAvatarPalette

// How FolderTabsSample draws itself. Places are measured from the start edge and mirrored where they are drawn
// (DrawScope.left), so right-to-left layouts get the mirrored picture with readable texts.

/** A drawn tab: its [icon], its [name], or null for a bar in its place, and its sample [count]. */
internal class SampleTab(
    val icon: Painter,
    val name: TextLayoutResult?,
    val count: TextLayoutResult,
)

/** What the drawing is made of: the [tabs], the other symbols, the first chat's count, and the [theme]. */
internal class SampleLook(
    val tabs: List<SampleTab>,
    val edit: Painter,
    val navigation: List<Painter>,
    val unread: TextLayoutResult,
    val theme: SampleTheme,
) {
    /** The tab bar's outline, which its tabs are clipped to. Kept, so a frame allocates no path. */
    val barOutline = Path()
}

/** The theme's tokens the drawing uses: color roles, spacing and sizes. */
internal class SampleTheme(
    val colors: ColorScheme,
    val spacing: PingogramSpacing,
    val sizes: PingogramSizes,
)

/** The whole picture: the navigation bar, then the chats and the tab bar where "Show tabs at bottom" puts them. */
internal fun DrawScope.drawSample(
    look: SampleLook,
    motion: SampleMotion,
) {
    val gap =
        look.theme.spacing.small
            .toPx()
    val bar =
        look.theme.sizes.avatarExtraSmall
            .toPx()
    val navigationTop = size.height - gap - bar
    drawNavigation(look, navigationTop)
    val bottom = motion.bottom.room
    drawChats(look, top = lerp(gap + bar + gap, gap, bottom))
    drawTabBar(look, motion, top = lerp(gap, navigationTop - gap - bar, bottom))
}

/** The left edge of something [width] wide that begins [start] from the start edge. */
private fun DrawScope.left(
    start: Float,
    width: Float,
): Float = if (layoutDirection == LayoutDirection.Rtl) size.width - start - width else start

private fun DrawScope.pill(
    color: Color,
    at: Offset,
    pillSize: Size,
    alpha: Float = 1f,
) = drawRoundRect(
    color = color,
    topLeft = Offset(left(at.x, pillSize.width), at.y),
    size = pillSize,
    cornerRadius = CornerRadius(pillSize.height / 2),
    alpha = alpha,
)

private fun DrawScope.symbol(
    painter: Painter,
    color: Color,
    at: Offset,
    side: Float,
    alpha: Float = 1f,
) = translate(left(at.x, side), at.y) { with(painter) { draw(Size(side, side), alpha, ColorFilter.tint(color)) } }

/** The floating navigation bar with its three places, the first one open. */
private fun DrawScope.drawNavigation(
    look: SampleLook,
    top: Float,
) {
    val gap =
        look.theme.spacing.small
            .toPx()
    val bar =
        look.theme.sizes.avatarExtraSmall
            .toPx()
    val icon =
        look.theme.sizes.inlineIconSmall
            .toPx()
    val width = size.width - 2 * gap
    pill(look.theme.colors.surfaceContainerHigh, Offset(gap, top), Size(width, bar))
    look.navigation.forEachIndexed { index, painter ->
        val color = if (index == 0) look.theme.colors.onSurface else look.theme.colors.onSurfaceVariant
        val center = gap + width * (index + HALF) / look.navigation.size
        symbol(painter, color, Offset(center - icon / 2, top + (bar - icon) / 2), icon)
    }
}

/** Two chats: an avatar in the app's avatar colors and bars for the name and the message, the first one unread. */
private fun DrawScope.drawChats(
    look: SampleLook,
    top: Float,
) {
    val gap =
        look.theme.spacing.small
            .toPx()
    val row =
        look.theme.sizes.avatarSmall
            .toPx()
    val avatar =
        look.theme.sizes.avatarExtraSmall
            .toPx()
    val badge =
        look.theme.sizes.inlineIconSmall
            .toPx()
    val textStart = gap + avatar + gap
    val textWidth = size.width - textStart - gap - badge - gap
    repeat(SAMPLE_CHATS) { index ->
        val center = top + row * index + row / 2
        val colors = VividAvatarPalette.of(AvatarIds[index])
        pill(colors.container, Offset(gap, center - avatar / 2), Size(avatar, avatar))
        val bar = Size(textWidth * NameWidths[index], gap)
        pill(look.theme.colors.onSurfaceVariant, Offset(textStart, center - gap - gap / SAMPLE_GAP_PARTS), bar)
        pill(
            look.theme.colors.outline,
            Offset(textStart, center + gap / SAMPLE_GAP_PARTS),
            bar.copy(width = textWidth),
        )
        if (index == 0) {
            val unread = look.theme.colors.primary to look.theme.colors.onPrimary
            drawBadge(look.unread, unread, Offset(size.width - gap - badge, center - badge / 2), Size(badge, badge))
        }
    }
}

/**
 * The tab bar at [top]: the tabs from its start, clipped to the room "Edit folders" leaves and fading into the bar at
 * its end when they do not fit, as the app's tabs do, so a name is never cut off mid-letter. They are clipped to the
 * bar's round ends too: without "Edit folders" that room reaches into the curve, where neither a tab nor the fade may
 * show outside the bar.
 */
private fun DrawScope.drawTabBar(
    look: SampleLook,
    motion: SampleMotion,
    top: Float,
) {
    val gap =
        look.theme.spacing.small
            .toPx()
    val inset =
        look.theme.spacing.extraSmall
            .toPx()
    val bar =
        look.theme.sizes.avatarExtraSmall
            .toPx()
    val icon =
        look.theme.sizes.inlineIconSmall
            .toPx()
    val width = size.width - 2 * gap
    val barColor = look.theme.colors.surfaceContainerHigh
    pill(barColor, Offset(gap, top), Size(width, bar))
    val editAt = Offset(gap + width - bar + (bar - icon) / 2, top + (bar - icon) / 2)
    symbol(look.edit, look.theme.colors.onSurfaceVariant, editAt, icon, motion.edit.alpha)
    val start = gap + inset
    val room = width - 2 * inset - (bar - inset) * motion.edit.room
    val roomLeft = left(start, room)
    val barLeft = left(gap, width)
    val outline = look.barOutline
    outline.rewind()
    outline.addRoundRect(RoundRect(barLeft, top, barLeft + width, top + bar, CornerRadius(bar / 2)))
    clipPath(outline) {
        clipRect(left = roomLeft, top = top, right = roomLeft + room, bottom = top + bar) {
            var cursor = start
            look.tabs.indices.forEach { cursor += drawTab(look, motion, it, Offset(cursor, top)) + inset }
            if (cursor - inset > start + room) {
                val fade =
                    look.theme.spacing.extraLarge
                        .toPx()
                fadeIntoBar(barColor, Offset(start + room, top), bar, fade)
            }
        }
    }
}

/** The bar's color over the last [fade] before [end], so tabs that do not fit fade out there. */
private fun DrawScope.fadeIntoBar(
    color: Color,
    end: Offset,
    height: Float,
    fade: Float,
) {
    val edge = left(end.x - fade, fade)
    val rtl = layoutDirection == LayoutDirection.Rtl
    val colors = if (rtl) listOf(color, Color.Transparent) else listOf(Color.Transparent, color)
    drawRect(
        Brush.horizontalGradient(colors, startX = edge, endX = edge + fade),
        Offset(edge, end.y),
        Size(fade, height),
    )
}

/**
 * The tab [index] beginning at [at], and how wide it is: its symbol, its name and its count as the settings ask. The
 * first tab is the open one, a tinted pill that keeps its name with icons alone; the others then carry their count on
 * their symbol.
 */
private fun DrawScope.drawTab(
    look: SampleLook,
    motion: SampleMotion,
    index: Int,
    at: Offset,
): Float {
    val tab = look.tabs[index]
    val selected = index == 0
    val gap =
        look.theme.spacing.small
            .toPx()
    val inset =
        look.theme.spacing.extraSmall
            .toPx()
    val bar =
        look.theme.sizes.avatarExtraSmall
            .toPx()
    val chip =
        look.theme.sizes.avatarInline
            .toPx()
    val icon =
        look.theme.sizes.inlineIconSmall
            .toPx()
    val names = if (selected) 1f else motion.names.room
    val namesAlpha = if (selected) 1f else motion.names.alpha
    val nameWidth =
        tab.name
            ?.size
            ?.width
            ?.toFloat() ?: look.theme.sizes.avatarSmall
            .toPx()
    val badgeWidth = maxOf(icon, tab.count.size.width + 2 * inset)
    val nameStart = at.x + gap + (icon + inset) * motion.icons.room
    val width = nameStart - at.x + nameWidth * names + (inset + badgeWidth) * motion.counters.room * names + gap
    val scheme = look.theme.colors
    if (selected) pill(scheme.secondaryContainer, Offset(at.x, at.y + (bar - chip) / 2), Size(width, chip))
    val content = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    symbol(tab.icon, content, Offset(at.x + gap, at.y + (bar - icon) / 2), icon, motion.icons.alpha)
    if (tab.name != null) {
        val nameAt = Offset(left(nameStart, nameWidth), at.y + (bar - tab.name.size.height) / 2)
        drawText(tab.name, content, nameAt, namesAlpha)
    } else {
        pill(scheme.outlineVariant, Offset(nameStart, at.y + (bar - gap) / 2), Size(nameWidth, gap), namesAlpha)
    }
    val badgeAt =
        Offset(
            x = lerp(at.x + gap + icon * BADGE_ON_ICON, nameStart + nameWidth + inset, names),
            y = lerp(at.y + inset / 2, at.y + (bar - icon) / 2, names),
        )
    val badge = if (selected) content to scheme.secondaryContainer else scheme.primary to scheme.onPrimary
    drawBadge(tab.count, badge, badgeAt, Size(badgeWidth, icon), motion.counters.alpha)
    return width
}

/** A count in its badge, [colors] being its container and its number. */
private fun DrawScope.drawBadge(
    count: TextLayoutResult,
    colors: Pair<Color, Color>,
    at: Offset,
    badge: Size,
    alpha: Float = 1f,
) {
    pill(colors.first, at, badge, alpha)
    val left = left(at.x, badge.width) + (badge.width - count.size.width) / 2
    drawText(count, colors.second, Offset(left, at.y + (badge.height - count.size.height) / 2), alpha)
}

private const val HALF = 0.5f

/** How far along its symbol a count begins on a tab that shows its icon alone, so the symbol stays readable. */
private const val BADGE_ON_ICON = 0.75f

/** The chats drawn, and how much of the text's room each one's name bar takes. */
private const val SAMPLE_CHATS = 2
private val NameWidths = listOf(0.5f, 0.35f)

/** Whose avatar colors the chats have, as the other demos' chats: any ids do. */
private val AvatarIds = listOf(4L, 1L)

/** The gap between a chat's two bars is the drawing's gap divided by this, half above and half below its middle. */
private const val SAMPLE_GAP_PARTS = 4
