package dev.kyralabs.pingogram.feature.settings.ui.messagemenu

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.domain.model.MessageMenuStyle
import dev.kyralabs.pingogram.core.ui.theme.sizes

/**
 * A small phone whose chat has the menu of a message open as [style] opens it (`docs/DESIGN_SYSTEM.md` §13.10 "Message
 * menu"), from the theme's color roles and mirrored in right-to-left: decorative. [demo] says how far the menu shows
 * and [chosen] how far the frame is `primary`, both read as it draws.
 */
@Composable
internal fun MenuSample(
    style: MessageMenuStyle,
    demo: MenuDemo,
    chosen: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val frame = if (colors.surface.luminance() < HALF) colors.outline else colors.outlineVariant
    val shape = MaterialTheme.shapes.largeIncreased
    val frameWidth = MaterialTheme.sizes.selectedCardOutline
    val phone =
        Modifier.width(MaterialTheme.sizes.menuSample).aspectRatio(PHONE_ASPECT_RATIO).clip(shape).drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            // Its outer half is outside the clip.
            val stroke = Stroke(frameWidth.toPx() * 2)
            onDrawBehind {
                scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
                    when (style) {
                        MessageMenuStyle.NextToMessage -> drawNextToMessage(colors, demo)
                        MessageMenuStyle.FromBottom -> drawFromBottom(colors, demo)
                    }
                }
                drawOutline(outline, lerp(frame, colors.primary, chosen()), style = stroke)
            }
        }
    Spacer(modifier.then(phone))
}

/** The message stays over the scrim; its reactions and its menu grow from it. */
private fun DrawScope.drawNextToMessage(
    colors: ColorScheme,
    demo: MenuDemo,
) {
    drawRect(colors.surface)
    draw(Messages, colors)
    draw(Bars, colors)
    drawRect(colors.scrim, alpha = SCRIM_ALPHA * demo.shown)
    draw(Pressed, colors)
    drawFinger(colors, demo)
    val end = size.width * (Pressed.left + Pressed.width)
    val top = size.height * Pressed.top
    scale(demo.opened, Offset(end, top)) { draw(Reactions, colors, demo.shown) }
    scale(demo.opened, Offset(end, top + size.height * Pressed.height)) { draw(Menu, colors, demo.shown) }
}

/** The messages move up with the sheet as it slides in over the scrim, so the pressed one stays in view above it. */
private fun DrawScope.drawFromBottom(
    colors: ColorScheme,
    demo: MenuDemo,
) {
    drawRect(colors.surface)
    translate(top = -size.height * RAISED * demo.opened) {
        draw(Messages, colors)
        draw(Pressed, colors)
        drawFinger(colors, demo)
    }
    draw(Bars, colors)
    drawRect(colors.scrim, alpha = SCRIM_ALPHA * demo.shown)
    translate(top = size.height * (1f - SHEET_TOP) * (1f - demo.opened)) { draw(Sheet, colors) }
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

/** The widths of the lines of the four actions; before the menus, which are made from them. */
private val ActionWidths = listOf(0.24f, 0.32f, 0.27f, 0.2f)

private val Reactions =
    listOf(Part(left = 0.34f, top = 0.35f, width = 0.58f, height = 0.08f) { surfaceContainerHigh }) +
        reactions(left = 0.39f, top = 0.366f, step = 0.13f, size = 0.086f)

private val Menu =
    listOf(Part(left = 0.44f, top = 0.57f, width = 0.48f, height = 0.27f) { surfaceContainerHigh }) +
        actions(left = 0.51f, top = 0.602f, step = 0.06f, scale = 1f)

private const val SHEET_TOP = 0.44f

/** Taller than what shows of it, for the spring's overshoot. */
private val Sheet =
    listOf(Part(left = 0f, top = SHEET_TOP, width = 1f, height = 0.8f) { surfaceContainerHigh }) +
        reactions(left = 0.12f, top = 0.49f, step = 0.2f, size = 0.14f) +
        actions(left = 0.12f, top = 0.62f, step = 0.09f, scale = 1.6f)

/** Four reactions, each round. */
private fun reactions(
    left: Float,
    top: Float,
    step: Float,
    size: Float,
) = List(REACTIONS) { index ->
    Part(left + index * step, top, size, size * PHONE_ASPECT_RATIO) { tertiary }
}

/** The same four actions in either menu, the last one deleting. */
private fun actions(
    left: Float,
    top: Float,
    step: Float,
    scale: Float,
) = ActionWidths.mapIndexed { index, width ->
    val deletes = index == ActionWidths.lastIndex
    Part(left, top + index * step, width * scale, ACTION_HEIGHT) { if (deletes) error else onSurfaceVariant }
}

private const val REACTIONS = 4
private const val ACTION_HEIGHT = 0.026f

/** How far the messages move up with the sheet, which leaves the pressed one just above it. */
private const val RAISED = 0.13f

/** A phone's width to its height. */
private const val PHONE_ASPECT_RATIO = 0.56f

/** The parts' corners and the finger's radius, as fractions of the phone's width; Material's scrim. */
private const val CORNER = 0.08f
private const val FINGER = 0.06f
private const val SCRIM_ALPHA = 0.32f
private const val HALF = 0.5f
