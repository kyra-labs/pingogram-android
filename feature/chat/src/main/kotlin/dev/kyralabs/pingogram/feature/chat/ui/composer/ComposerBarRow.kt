package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.privacy.heldPrivacyCover
import dev.kyralabs.pingogram.feature.chat.ui.privacy.privacyHeld
import dev.kyralabs.pingogram.feature.chat.ui.sendas.SendAsButton
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The strip at the top of the composer's bar while it replies or edits (`REQUIREMENTS.md` FR-C5, FR-C6):
 * `secondaryContainer` with `largeIncreased` corners (the bar's 28 dp less its 8 dp padding), everything on it in
 * `onSecondaryContainer`: the reply or edit icon (a quote mark for a quote reply), a title (the replied message's
 * sender, "Reply to Ada in Team chat" for a message of another chat, or "Editing") over one line of the message (of the
 * quoted part), and a close button. Tapping the strip shows the message in the list ([onShow]), except one
 * of another chat; the close button ends the reply or edit ([onClose]). While editing a message whose media can be
 * replaced, a "Replace" button with a tooltip comes before it ([onReplace]), which opens the picker.
 */
@Composable
internal fun ComposerBarRow(
    bar: ComposerBar,
    onShow: (messageId: Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onReplace: () -> Unit = {},
) {
    val spacing = MaterialTheme.spacing
    val look = stripLook(bar)
    val opens = !(bar is ComposerBar.Reply && bar.isElsewhere)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val showLabel = stringResource(R.string.composer_bar_show)
            val open =
                Modifier.clickable(onClickLabel = showLabel, role = Role.Button) { onShow(bar.messageId) }
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .then(if (opens) open else Modifier)
                        .padding(start = spacing.medium, top = spacing.small, bottom = spacing.small),
                horizontalArrangement = Arrangement.spacedBy(spacing.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painter = painterResource(look.icon), contentDescription = look.iconLabel)
                BarTexts(title = look.title, preview = bar.preview.resolve())
            }
            (bar as? ComposerBar.Edit)?.replace?.let { replace -> ReplaceButton(replace, onReplace) }
            IconButton(onClick = onClose) {
                Icon(painter = painterResource(UiR.drawable.ic_close), contentDescription = look.closeLabel)
            }
        }
    }
}

/** What a strip shows: its symbol, with what screen readers hear for it, its title and its close label. */
private class StripLook(
    @param:DrawableRes val icon: Int,
    val iconLabel: String?,
    val title: String?,
    val closeLabel: String,
)

@Composable
private fun stripLook(bar: ComposerBar): StripLook =
    when (bar) {
        is ComposerBar.Reply -> {
            StripLook(
                icon = if (bar.isQuote) R.drawable.ic_format_quote else UiR.drawable.ic_reply,
                iconLabel = if (bar.isQuote) stringResource(R.string.quote_label) else null,
                title = bar.sender?.resolve(),
                closeLabel = stringResource(R.string.composer_reply_cancel),
            )
        }

        is ComposerBar.Edit -> {
            StripLook(
                icon = UiR.drawable.ic_edit,
                iconLabel = null,
                title = stringResource(R.string.composer_edit_title),
                closeLabel = stringResource(R.string.composer_edit_cancel),
            )
        }
    }

/**
 * The strip's title over its one-line preview, both in the strip's content color; the privacy screen holds the
 * preview back, while editing too.
 */
@Composable
private fun BarTexts(
    title: String?,
    preview: String,
) {
    Column {
        title?.let {
            Text(
                text = it,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge.userContent,
            )
        }
        val previewStyle = MaterialTheme.typography.bodyMedium.userContent
        Text(
            text = preview,
            modifier = Modifier.privacyHeld(heldPrivacyCover(previewStyle)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = previewStyle,
        )
    }
}

/** "Replace photo or video" or "Replace file", an icon button with its tooltip, for the edited message's media. */
@OptIn(ExperimentalMaterial3Api::class) // TooltipBox
@Composable
private fun ReplaceButton(
    replace: ReplaceMedia,
    onClick: () -> Unit,
) {
    val label =
        stringResource(
            when (replace) {
                ReplaceMedia.Media -> R.string.composer_replace_media
                ReplaceMedia.Document -> R.string.composer_replace_file
            },
        )
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            Icon(painter = painterResource(R.drawable.ic_swap_horiz), contentDescription = label)
        }
    }
}

@PingogramPreviews
@Composable
private fun ComposerReplyBarPreview() {
    PingogramPreview {
        ComposerBarRow(
            ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain("Is the meetup still on for tonight?")),
            onShow = {},
            onClose = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun ComposerQuoteBarPreview() {
    PingogramPreview {
        ComposerBarRow(
            ComposerBar.Reply(1, UiText.Plain("Ada Lovelace"), UiText.Plain("still on for tonight"), isQuote = true),
            onShow = {},
            onClose = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun ComposerReplyElsewhereBarPreview() {
    PingogramPreview {
        ComposerBarRow(
            ComposerBar.Reply(
                1,
                UiText.Plain("Reply to Ada Lovelace in Compose Developers"),
                UiText.Plain("Is the meetup still on for tonight?"),
                isElsewhere = true,
            ),
            onShow = {},
            onClose = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun ComposerReplaceBarPreview() {
    PingogramPreview {
        ComposerBarRow(
            ComposerBar.Edit(1, UiText.resource(UiR.string.preview_photo), canBeEmpty = true, ReplaceMedia.Media),
            onShow = {},
            onClose = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun ComposerEditBarPreview() {
    PingogramPreview {
        ComposerBarRow(
            ComposerBar.Edit(1, UiText.Plain("Morning! I finished the draft of the talk."), canBeEmpty = false),
            onShow = {},
            onClose = {},
        )
    }
}

/** The send-as avatar, where there is one, first in the bar, before the field and its buttons ([content]). */
@Composable
internal fun ComposerPillRow(
    composer: ComposerUiState.Available,
    onSendAs: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Row(verticalAlignment = Alignment.Bottom) {
        composer.sendAs?.let { SendAsButton(it, onSendAs) }
        content()
    }
}
