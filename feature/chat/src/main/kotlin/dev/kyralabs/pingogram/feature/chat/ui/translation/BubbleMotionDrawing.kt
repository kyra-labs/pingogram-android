package dev.kyralabs.pingogram.feature.chat.ui.translation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.LayoutDirection
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.ui.BubbleMeta
import dev.kyralabs.pingogram.feature.chat.ui.ChatItem
import dev.kyralabs.pingogram.feature.chat.ui.TextLayoutHolder
import dev.kyralabs.pingogram.feature.chat.ui.TranslationMark

/** Layout id of a bubble's whole meta fading out ([LeavingMeta]), which the bubble's layout leaves where it was. */
internal object LeavingMetaLayoutId

/** Layout id of a label fading out in a bubble's meta ([LeavingMeta]), which its layout puts where the meta starts. */
internal object LeavingLabelLayoutId

/**
 * What a bubble's texts show through on the way ([BubbleMotion.window]), in px from the bubble's top start: its bounds
 * down to [bottom] (the link preview's top, else its own), but for what slides over them of the meta, from [metaStart]
 * and [metaTop] to the end. The texts start [start] and [top] in.
 */
internal data class TextWindow(
    val width: Int,
    val bottom: Int,
    val start: Int,
    val top: Int,
    val metaStart: Int,
    val metaTop: Int,
)

/** [text] of a changing bubble: at its alpha, within the bubble as its size moves and clear of its meta. */
private fun Modifier.fadingText(
    motion: BubbleMotion,
    text: Fading<*>,
): Modifier =
    fading(text.alpha).drawWithContent {
        val window = motion.window
        if (window == null) drawContent() else drawIn(window, clearOfMeta = motion.keepsClear(text))
    }

private fun ContentDrawScope.drawIn(
    window: TextWindow,
    clearOfMeta: Boolean,
) {
    val ltr = layoutDirection == LayoutDirection.Ltr
    val left = if (ltr) -window.start.toFloat() else size.width + window.start - window.width
    val right = left + window.width
    val bottom = (window.bottom - window.top).toFloat()
    val metaTop = if (clearOfMeta) (window.metaTop - window.top).toFloat() else bottom
    clipRect(left = left, top = -window.top.toFloat(), right = right, bottom = bottom) {
        clipRect(
            left = if (ltr) left + window.metaStart else left,
            top = metaTop.coerceAtMost(bottom),
            right = if (ltr) right else right - window.metaStart,
            bottom = bottom,
            clipOp = ClipOp.Difference,
        ) { this@drawIn.drawContent() }
    }
}

/** At [alpha], drawn without a buffer: only the faint blocks behind a code or a quote lie under a text. */
private fun Modifier.fading(alpha: Animatable<Float, *>): Modifier =
    graphicsLayer {
        this.alpha = alpha.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }

/**
 * The [label] a changing bubble's meta shows, fading in, and its symbol. One that comes stays where it will be; one
 * that takes another's place slides from where that one began.
 */
private fun Modifier.fadingLabel(
    motion: BubbleMotion,
    label: Fading<*>,
): Modifier =
    fading(label.alpha).layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            val down = motion.frame?.let { it.labelBottom - it.metaBottom } ?: 0
            placeable.placeRelative(motion.labelOffset, down)
        }
    }

/** The text of the label shown: [clearOfTime], whose room it sets with its width. */
private fun Modifier.shownLabelText(motion: BubbleMotion): Modifier =
    clearOfTime(motion).layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        motion.labelWidth = placeable.width
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** Clips a label's text where the time beside it starts, while one label turns into another of another width. */
private fun Modifier.clearOfTime(motion: BubbleMotion): Modifier =
    drawWithContent {
        val room = motion.labelRoom.toFloat().coerceAtMost(size.width)
        val ltr = layoutDirection == LayoutDirection.Ltr
        clipRect(left = if (ltr) 0f else size.width - room, right = if (ltr) room else size.width) {
            this@drawWithContent.drawContent()
        }
    }

/** A bubble that is changing ([shown]), clipped to its bounds as they move over what is in its place already. */
internal fun Modifier.clipChange(shown: ShownBubble): Modifier =
    if (shown.motion == null) this else drawWithContent { clipRect { this@drawWithContent.drawContent() } }

/** Each text or caption of [shown], as [text] shows it: the one it has and, in a change, the ones that fade out. */
@Composable
internal fun BubbleTexts(
    shown: ShownBubble,
    text: @Composable (ChatItem.Bubble, TextLayoutHolder, Modifier) -> Unit,
) {
    val motion = shown.motion
    shown.texts.filter { it.hasText }.forEach { each ->
        key(each.id) {
            val fading = motion?.texts?.find { it.value === each }
            val modifier =
                remember(motion, fading) {
                    if (motion != null && fading != null) Modifier.fadingText(motion, fading) else Modifier
                }
            text(each.bubble, each.layout, modifier)
        }
    }
}

/** The meta of [bubble] where it shows its time and, in a change, what fades out over it. */
@Composable
internal fun ShownMeta(
    shown: ShownBubble,
    bubble: ChatItem.Bubble,
    colors: BubbleColors,
) {
    val motion = shown.motion
    if (bubble.showsTime) {
        BubbleMeta(
            bubble = bubble,
            colors = colors,
            // Fades with its label where the bubble shows its time only with one.
            modifier = motion?.let { Modifier.fading(it.meta) } ?: Modifier,
            labelModifier = motion?.let { Modifier.fadingLabel(it, it.labels.last()) } ?: Modifier,
            labelTextModifier = motion?.let { Modifier.shownLabelText(it) } ?: Modifier,
        )
    }
    if (motion != null) LeavingMeta(motion, bubble.showsTime, colors)
}

/**
 * What fades out over the meta of a changing bubble: the labels before the one it shows, and its whole meta where it no
 * longer shows its time.
 */
@Composable
private fun LeavingMeta(
    motion: BubbleMotion,
    showsTime: Boolean,
    colors: BubbleColors,
) {
    if (!showsTime && motion.metaOf.showsTime) {
        BubbleMeta(
            bubble = motion.metaOf,
            colors = colors,
            modifier = Modifier.layoutId(LeavingMetaLayoutId).fading(motion.meta),
            labelModifier = Modifier.fadingLabel(motion, motion.labels.last()),
            labelTextModifier = Modifier.shownLabelText(motion),
        )
    }
    val style = MaterialTheme.typography.labelSmall
    motion.labels.dropLast(1).forEach { label ->
        key(label) {
            Row(
                modifier = Modifier.layoutId(LeavingLabelLayoutId).fading(label.alpha),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                label.value?.let {
                    TranslationMark(it, colors.secondaryContent, style, textModifier = Modifier.clearOfTime(motion))
                }
            }
        }
    }
}
