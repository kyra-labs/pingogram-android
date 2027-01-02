package dev.kyralabs.pingogram.feature.chat.ui.transcription

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.TranscriptionEvent
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What stands under a transcript: where it was made ("Transcribed automatically", or "On this phone" on the first one),
 * the language it was made in where another can be chosen, "Hide text" and, where the text is cut ([showsMore]), "Show
 * more".
 */
@Composable
internal fun TranscriptActions(
    messageId: Long,
    transcript: BubbleTranscript.Shown,
    showsMore: Boolean,
    colors: BubbleColors,
    onEvent: (ChatEvent) -> Unit,
) {
    val languages = transcript.languages
    if (languages == null) {
        ActionsFlow(
            start = { TranscriptTag(transcript, colors) },
            buttons = { TranscriptButtons(messageId, showsMore, colors, onEvent) },
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        )
    } else {
        TranscriptTag(transcript, colors)
        languages.failed?.let { LanguageFailed(it, colors) }
        ActionsFlow(
            start = {
                TranscriptLanguageChoice(
                    languages = languages,
                    colors = colors,
                    onChoose = { onEvent(TranscriptionEvent.ChooseLanguage(messageId, it)) },
                )
            },
            buttons = { TranscriptButtons(messageId, showsMore, colors, onEvent) },
        )
    }
}

/**
 * [start] and, at the end, the [buttons]: on one line where all of it fits, else the buttons go to the next line, and
 * the last of them to one more where they do not fit side by side.
 */
@Composable
private fun ActionsFlow(
    start: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
) {
    FlowRow(
        // Full width from the start: the first line is placed before the next one widens the row, so right to left it
        // would not start at the edge.
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalArrangement = verticalArrangement,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        start()
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            // As wide as the labels on one line, so the row breaks before a label does.
            FlowRow(
                modifier = Modifier.width(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall, Alignment.End),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) { buttons() }
        }
    }
}

/** Where the transcript was made: "Transcribed automatically", or "On this phone" on the first one. */
@Composable
private fun TranscriptTag(
    transcript: BubbleTranscript.Shown,
    colors: BubbleColors,
) {
    val tag =
        when {
            transcript.isAutomatic -> R.string.transcription_automatic
            transcript.showsNotice -> R.string.transcription_on_this_phone
            else -> return
        }
    Text(
        text = stringResource(tag),
        color = colors.secondaryContent,
        style = MaterialTheme.typography.labelSmall,
    )
}

/** "Hide text" and, on a transcript that is cut, "Show more". */
@Composable
private fun TranscriptButtons(
    messageId: Long,
    showsMore: Boolean,
    colors: BubbleColors,
    onEvent: (ChatEvent) -> Unit,
) {
    TextButton(
        onClick = { onEvent(TranscriptionEvent.Hide(messageId)) },
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.textButtonColors(contentColor = colors.content),
    ) {
        Text(stringResource(R.string.transcription_hide))
    }
    if (showsMore) {
        FilledTonalButton(
            onClick = { onEvent(TranscriptionEvent.ShowMore(messageId)) },
            shapes = ButtonDefaults.shapes(),
            colors =
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.block,
                    contentColor = colors.blockContent,
                ),
        ) {
            // The arrow is measured first, so a label of two lines leaves it its room.
            Text(stringResource(R.string.transcription_show_more), Modifier.weight(1f, fill = false))
            Icon(
                painter = painterResource(UiR.drawable.ic_keyboard_arrow_down),
                contentDescription = null,
                modifier = Modifier.padding(start = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize),
            )
        }
    }
}
