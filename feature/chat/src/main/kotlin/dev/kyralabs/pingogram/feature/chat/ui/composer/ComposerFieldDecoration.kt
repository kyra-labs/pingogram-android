package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.text.customEmoji
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.composerBarColor
import dev.kyralabs.pingogram.core.ui.theme.spacing
import kotlin.math.roundToInt

/**
 * The text field's decoration: Material's filled text field in [colors], without a label. A pill (`extraLarge`), with
 * `spacing.extraSmall` around everything and `spacing.medium` above and below the text, 56 dp at one line as
 * `TextField`; in the composer's bar ([scrollInBar], the field's scroll there) no container and nothing around it, so
 * one line is as tall as the round button beside it, and the text fades out at its top.
 */
@Suppress("LongParameterList") // The decorator's own inputs: the field's state, its transformation and its slots.
@Composable
internal fun fieldDecorator(
    text: ComposerText,
    lineLimits: TextFieldLineLimits,
    scrollInBar: ScrollState?,
    outputTransformation: OutputTransformation,
    interactionSource: MutableInteractionSource,
    colors: TextFieldColors,
    placeholder: String,
    hint: InlineHintText?,
    customEmoji: FieldCustomEmoji?,
): TextFieldDecorator {
    val shape = MaterialTheme.shapes.extraLarge
    val spacing = MaterialTheme.spacing
    val fade =
        scrollInBar?.let { Modifier.edgeFades(it, composerBarColor(), spacing.large, atBottom = false) } ?: Modifier
    val material =
        TextFieldDefaults.decorator(
            state = text.state,
            enabled = true,
            lineLimits = lineLimits,
            outputTransformation = outputTransformation,
            interactionSource = interactionSource,
            // One line, so an empty field is never taller than one with a word in it.
            placeholder = {
                Text(
                    placeholder,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            colors = colors,
            contentPadding =
                TextFieldDefaults.contentPaddingWithoutLabel(
                    // In the bar beside the buttons' touch targets; else 16 dp from the pill's sides, with the padding
                    // around everything.
                    start = if (scrollInBar != null) spacing.small else spacing.medium,
                    top = spacing.small,
                    end = if (scrollInBar != null) spacing.extraSmall else spacing.medium,
                    bottom = spacing.small,
                ),
            // Drawn below, behind the padding around everything too.
            container = {},
        )
    return TextFieldDecorator { innerTextField ->
        Box(propagateMinConstraints = true) {
            if (scrollInBar == null) {
                TextFieldDefaults.Container(
                    enabled = true,
                    isError = false,
                    interactionSource = interactionSource,
                    modifier = Modifier.matchParentSize(),
                    colors = colors,
                    shape = shape,
                )
            }
            Box(
                modifier = if (scrollInBar == null) Modifier.padding(spacing.extraSmall) else Modifier,
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) {
                    material.Decoration {
                        val emoji = customEmoji?.let { Modifier.customEmoji(it.renderer, it.layout, it.tint, it.field) }
                        Box(fade.then(emoji ?: Modifier)) {
                            innerTextField()
                            hint?.let { InlineHint(it) }
                        }
                    }
                }
            }
        }
    }
}

/** A hint ([text]) drawn after the text of the field whose layout [layout] holds. */
internal class InlineHintText(
    val text: String,
    val layout: TextLayoutHolder,
)

/**
 * [hint]'s text in the placeholder's style (`bodyLarge`, `onSurfaceVariant`) right after the field's text, on its last
 * line, ending in "…" where it does not fit; placed in the layout phase from the text's layout, so typing moves it
 * without composing it again. Beside text that runs left to right it follows on the right, whatever the layout's
 * direction, as the text does.
 */
@Composable
private fun InlineHint(hint: InlineHintText) {
    Text(
        text = hint.text,
        modifier =
            Modifier.layout { measurable, constraints ->
                val text = hint.layout.result
                val end = text?.layoutInput?.text?.length ?: 0
                val x = text?.getHorizontalPosition(end, usePrimaryDirection = true)?.roundToInt() ?: 0
                val top = text?.let { it.getLineTop(it.lineCount - 1).roundToInt() } ?: 0
                val width = (constraints.maxWidth - x).coerceAtLeast(0)
                val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = width, minHeight = 0))
                layout(0, 0) { placeable.place(x, top) }
            },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyLarge.userContent,
    )
}
