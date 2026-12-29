package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.settings.ui.demo.ChoicePicture

/**
 * A small phone whose chat has the menu of a message open as [style] opens it (`docs/DESIGN_SYSTEM.md` §13.10 "Message
 * menu"), from the theme's color roles and mirrored in right-to-left: decorative. [demo] says how far the menu shows,
 * [contents] what it has and [chosen] how far the frame is `primary`, all read as it draws.
 */
@Composable
internal fun MenuSample(
    style: MessageMenuStyle,
    demo: MenuDemo,
    contents: MenuContents,
    chosen: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    ChoicePicture(chosen, modifier.width(MaterialTheme.sizes.menuSample).aspectRatio(PHONE_ASPECT_RATIO)) {
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            when (style) {
                MessageMenuStyle.NextToMessage -> drawNextToMessage(colors, demo, contents)
                MessageMenuStyle.FromBottom -> drawFromBottom(colors, demo, contents)
            }
        }
    }
}

/** The message stays over the scrim; its reactions and its menu grow from it. */
private fun DrawScope.drawNextToMessage(
    colors: ColorScheme,
    demo: MenuDemo,
    contents: MenuContents,
) {
    drawRect(colors.surface)
    draw(Messages, colors)
    draw(Bars, colors)
    drawRect(colors.scrim, alpha = SCRIM_ALPHA * demo.shown)
    draw(Pressed, colors)
    drawFinger(colors, demo)
    val end = size.width * (Pressed.left + Pressed.width)
    val top = size.height * Pressed.top
    scale(demo.opened, Offset(end, top)) {
        draw(Reactions, colors, demo.shown * contents.reactions.shown)
    }
    scale(demo.opened, Offset(end, top + size.height * Pressed.height)) {
        draw(Menu, colors, demo.shown)
        draw(MenuActions, contents, colors, demo.shown)
    }
}

/**
 * The messages move up with the sheet as it slides in over the scrim, so the pressed one stays in view above it.
 * Without reactions the sheet is lower by their row, which leaves the message where it was.
 */
private fun DrawScope.drawFromBottom(
    colors: ColorScheme,
    demo: MenuDemo,
    contents: MenuContents,
) {
    drawRect(colors.surface)
    translate(top = -size.height * RAISED * demo.opened * contents.reactions.room) {
        draw(Messages, colors)
        draw(Pressed, colors)
        drawFinger(colors, demo)
    }
    draw(Bars, colors)
    drawRect(colors.scrim, alpha = SCRIM_ALPHA * demo.shown)
    translate(top = size.height * (1f - SHEET_TOP) * (1f - demo.opened)) {
        translate(top = size.height * RAISED * (1f - contents.reactions.room)) {
            draw(Sheet, colors)
            draw(SheetReactions, colors, contents.reactions.shown)
        }
        draw(SheetActions, contents, colors)
    }
}

private fun DrawScope.drawFinger(
    colors: ColorScheme,
    demo: MenuDemo,
) = drawCircle(
    color = colors.onPrimary,
    radius = size.width * FINGER,
    center =
        Offset(
            size.width * (Pressed.left + Pressed.width / 2),
            size.height * (Pressed.top + Pressed.height / 2),
        ),
    alpha = demo.pressed.coerceIn(0f, 1f),
)

/** With "More" the last of the everyday actions is gone, deleting is in its place and "More" in that of deleting. */
private fun DrawScope.draw(
    actions: Actions,
    contents: MenuContents,
    colors: ColorScheme,
    alpha: Float = 1f,
) {
    draw(actions.everyday, colors, alpha)
    draw(actions.underMore, colors, alpha * (1f - contents.more.shown))
    translate(top = -size.height * actions.step * contents.more.room) { draw(actions.delete, colors, alpha) }
    draw(actions.more, colors, alpha * contents.more.shown)
}

private fun DrawScope.draw(
    parts: List<Part>,
    colors: ColorScheme,
    alpha: Float = 1f,
) = parts.forEach { draw(it, colors, alpha) }

private fun DrawScope.draw(
    part: Part,
    colors: ColorScheme,
    alpha: Float = 1f,
) = drawRoundRect(
    color = part.color(colors),
    topLeft = Offset(size.width * part.left, size.height * part.top),
    size = Size(size.width * part.width, size.height * part.height),
    cornerRadius = CornerRadius(size.width * CORNER),
    alpha = alpha.coerceIn(0f, 1f),
)

/** A part of the phone: its color role, and its place as fractions of the phone's size. */
private class Part(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val color: ColorScheme.() -> Color,
)

private val Messages =
    listOf(
        Part(left = 0.08f, top = 0.15f, width = 0.52f, height = 0.07f) { surfaceContainerHighest },
        Part(left = 0.4f, top = 0.24f, width = 0.52f, height = 0.07f) { primaryContainer },
        Part(left = 0.08f, top = 0.33f, width = 0.6f, height = 0.1f) { surfaceContainerHighest },
        Part(left = 0.08f, top = 0.57f, width = 0.46f, height = 0.07f) { surfaceContainerHighest },
        Part(left = 0.08f, top = 0.66f, width = 0.62f, height = 0.1f) { surfaceContainerHighest },
    )

/** The message whose menu is open. */
private val Pressed = Part(left = 0.34f, top = 0.45f, width = 0.58f, height = 0.1f) { primary }

/** The header, over what scrolls under it, with an avatar and a name, and the composer. */
private val Bars =
    listOf(
        Part(left = 0f, top = -0.1f, width = 1f, height = 0.23f) { surface },
        Part(left = 0.08f, top = 0.045f, width = 0.1f, height = 0.056f) { secondaryContainer },
        Part(left = 0.24f, top = 0.06f, width = 0.36f, height = 0.026f) { onSurfaceVariant },
        Part(left = 0.08f, top = 0.86f, width = 0.84f, height = 0.09f) { surfaceContainerHigh },
    )

private val Reactions =
    listOf(Part(left = 0.34f, top = 0.35f, width = 0.58f, height = 0.08f) { surfaceContainerHigh }) +
        reactions(left = 0.39f, top = 0.366f, step = 0.13f, size = 0.086f)

private val Menu = Part(left = 0.44f, top = 0.57f, width = 0.48f, height = 0.27f) { surfaceContainerHigh }
private val MenuActions = Actions(left = 0.51f, top = 0.602f, step = 0.06f, scale = 1f)

private const val SHEET_TOP = 0.44f

/** Taller than what shows of it, for the spring's overshoot. */
private val Sheet = Part(left = 0f, top = SHEET_TOP, width = 1f, height = 0.8f) { surfaceContainerHigh }
private val SheetReactions = reactions(left = 0.12f, top = 0.49f, step = 0.2f, size = 0.14f)
private val SheetActions = Actions(left = 0.12f, top = 0.62f, step = 0.09f, scale = 1.6f)

/** Four reactions, each round. */
private fun reactions(
    left: Float,
    top: Float,
    step: Float,
    size: Float,
) = List(REACTIONS) { index ->
    Part(left + index * step, top, size, size * PHONE_ASPECT_RATIO) { tertiary }
}

/** The same four actions in either menu, a line each, [step] apart, the last one deleting; and "More". */
private class Actions(
    private val left: Float,
    private val top: Float,
    val step: Float,
    private val scale: Float,
) {
    val everyday = listOf(line(0, width = 0.24f), line(1, width = 0.32f))
    val underMore = line(2, width = 0.27f)
    val delete = line(3, width = 0.2f) { error }
    val more = line(3, width = 0.16f)

    private fun line(
        place: Int,
        width: Float,
        color: ColorScheme.() -> Color = { onSurfaceVariant },
    ) = Part(left, top + place * step, width * scale, ACTION_HEIGHT, color)
}

private const val REACTIONS = 4
private const val ACTION_HEIGHT = 0.026f

/** How far the messages move up with the sheet, so the pressed one is just above it: as much as its reactions take. */
private const val RAISED = 0.13f

/** A phone's width to its height. */
private const val PHONE_ASPECT_RATIO = 0.56f

/** The parts' corners and the finger's radius, as fractions of the phone's width; Material's scrim. */
private const val CORNER = 0.08f
private const val FINGER = 0.06f
private const val SCRIM_ALPHA = 0.32f
