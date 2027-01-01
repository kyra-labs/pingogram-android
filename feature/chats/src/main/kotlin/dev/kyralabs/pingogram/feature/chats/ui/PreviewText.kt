package dev.kyralabs.pingogram.feature.chats.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.Tracking
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.trackingOf
import dev.kyralabs.pingogram.core.ui.theme.typographyFor
import dev.kyralabs.pingogram.feature.chats.R

/**
 * A row's preview: [styled] for the second line, [text] for the row's description, and the line's [tracking]
 * ([trackingOf]), taken once here rather than each time the row composes.
 */
internal class PreviewText(
    val styled: AnnotatedString,
    val text: String,
    val tracking: Tracking? = null,
)

/**
 * The second line of a row: typing in `primary`; "Draft:" in `tertiary` before the draft; the sender in `onSurface`
 * before the message, which is in `error` if it failed to send ([isFailed]); the rest, a secret chat's state too, in
 * the row's `onSurfaceVariant`. On the row's `secondaryContainer` all of it is in one color ([PreviewText.shownIn]).
 * Built again only when its texts or colors change.
 */
@Composable
internal fun previewText(
    preview: ChatPreview,
    isFailed: Boolean,
): PreviewText {
    val colors = MaterialTheme.colorScheme
    val parts =
        when (preview) {
            is ChatPreview.Action -> {
                PreviewParts(text = preview.text.resolve(), textColor = colors.primary)
            }

            is ChatPreview.Draft -> {
                PreviewParts(stringResource(R.string.chat_list_draft), colors.tertiary, preview.text.resolve())
            }

            is ChatPreview.Message -> {
                PreviewParts(
                    label = preview.sender?.let { stringResource(R.string.chat_list_sender, it.resolve()) },
                    labelColor = colors.onSurface,
                    text = preview.text.resolve(),
                    textColor = if (isFailed) colors.error else Color.Unspecified,
                )
            }

            is ChatPreview.SecretChat -> {
                PreviewParts(text = preview.text.resolve())
            }

            ChatPreview.None -> {
                PreviewParts(text = "")
            }
        }
    return remember(parts) { parts.toPreviewText() }
}

/**
 * This preview after [time] ("9:41 AM · Alice: Hi"), in tabular figures, for rows that show their time on the preview's
 * line ([timeOnPreviewLine]). The description's [PreviewText.text] stays the same: it names the time elsewhere.
 */
internal fun PreviewText.after(time: String): PreviewText {
    val styled =
        buildAnnotatedString {
            withStyle(SpanStyle(fontFeatureSettings = TABULAR_FIGURES)) { append(time) }
            append(TIME_SEPARATOR)
            append(this@after.styled)
        }
    return PreviewText(styled, text, trackingOf(styled))
}

/**
 * The line in [ink]: [PreviewText.styled], and without its parts' own colors on the row's `secondaryContainer`. A text
 * takes its parts' colors as it composes, so this is all a lifted row composes again, and only where there are some.
 */
@Composable
internal fun PreviewText.shownIn(ink: RowInk): AnnotatedString {
    val hasColors = styled.spanStyles.any { it.item.color.isSpecified }
    return if (hasColors && ink.isOnContainer) remember(styled) { styled.inOneColor() } else styled
}

private fun AnnotatedString.inOneColor() =
    AnnotatedString(text, spanStyles.map { it.copy(item = it.item.copy(color = Color.Unspecified)) })

private const val TABULAR_FIGURES = "tnum"
private const val TIME_SEPARATOR = " · "

/** The label ("Draft:", "Alice:") and the text of a preview, each in its color. */
private data class PreviewParts(
    val label: String? = null,
    val labelColor: Color = Color.Unspecified,
    val text: String,
    val textColor: Color = Color.Unspecified,
) {
    fun toPreviewText(): PreviewText {
        val styled =
            buildAnnotatedString {
                if (label != null) {
                    withStyle(SpanStyle(color = labelColor)) { append(label) }
                    append(' ')
                }
                withStyle(SpanStyle(color = textColor)) { append(text) }
            }
        return PreviewText(styled, if (label != null) "$label $text" else text, trackingOf(styled))
    }
}

/**
 * One line, in `bodyMedium` and the row's [ink], with the sender inline: Material's two-line list item, 72 dp rows of one height
 * (`docs/DESIGN_SYSTEM.md` §6–7), after the kind of message ([contentIcon], §13.3). Screen
 * readers get the row's description instead.
 */
@Composable
internal fun ChatPreviewText(
    preview: PreviewText,
    ink: RowInk,
    @DrawableRes contentIcon: Int? = null,
) {
    val text =
        @Composable {
            Text(
                text = preview.shownIn(ink),
                color = ink.text,
                modifier = Modifier.clearAndSetSemantics {},
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = MaterialTheme.typographyFor(preview.tracking).bodyMedium.userContent,
            )
        }
    if (contentIcon == null) {
        text()
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InlineIcon(contentIcon, ink.text, MaterialTheme.sizes.inlineIconSmall)
            text()
        }
    }
}

/**
 * A row's [ChatPreviewText] for [item] (audit MM-05): when the kind of preview changes (typing, a draft, a message, one
 * that failed to send), the new line crossfades into the old one's place on the fast effects spring; a new message of
 * the same kind replaces the text at once. At rest it is the line alone ([AnimatedOnChange]).
 */
@Composable
internal fun RowPreviewText(
    item: ChatListItemModel,
    preview: PreviewText,
    ink: RowInk,
) {
    val shown = ShownPreview(previewKind(item), preview, (item.preview as? ChatPreview.Message)?.contentIcon)
    AnimatedOnChange(
        target = shown,
        key = { it.kind },
        animated = { transition ->
            val motion = MaterialTheme.motionScheme
            transition.AnimatedContent(
                transitionSpec = { fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                contentKey = { it.kind },
            ) { ChatPreviewText(it.preview, ink, it.contentIcon) }
        },
    ) { ChatPreviewText(it.preview, ink, it.contentIcon) }
}

/** The kinds of preview a row crossfades between ([RowPreviewText]). */
private enum class PreviewKind { Typing, Draft, Message, Failed, Other }

private fun previewKind(item: ChatListItemModel): PreviewKind =
    when (item.preview) {
        is ChatPreview.Action -> {
            PreviewKind.Typing
        }

        is ChatPreview.Draft -> {
            PreviewKind.Draft
        }

        is ChatPreview.Message -> {
            if (item.outgoingStatus == OutgoingStatus.Failed) PreviewKind.Failed else PreviewKind.Message
        }

        else -> {
            PreviewKind.Other
        }
    }

/** What [RowPreviewText] shows: its [preview] line, after the kind of message ([contentIcon]). */
private class ShownPreview(
    val kind: PreviewKind,
    val preview: PreviewText,
    @DrawableRes val contentIcon: Int?,
)
