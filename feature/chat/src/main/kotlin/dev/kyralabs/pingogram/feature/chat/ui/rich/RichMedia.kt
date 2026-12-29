package dev.kyralabs.pingogram.feature.chat.ui.rich

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import dev.kyralabs.pingogram.core.domain.model.InlineKeyboardButtonType
import dev.kyralabs.pingogram.core.domain.model.RichBlock
import dev.kyralabs.pingogram.core.domain.model.RichCaption
import dev.kyralabs.pingogram.core.domain.model.richMediaId
import dev.kyralabs.pingogram.core.ui.link.rememberAppUriHandler
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.sharedMediaBounds
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.content.GifBadge
import dev.kyralabs.pingogram.feature.chat.ui.content.PhotoImage
import dev.kyralabs.pingogram.feature.chat.ui.content.PlayBadge
import dev.kyralabs.pingogram.feature.chat.ui.content.VideoStill
import dev.kyralabs.pingogram.feature.chat.ui.content.VideoThumbnail
import dev.kyralabs.pingogram.feature.chat.ui.content.filledMediaRequestSize
import dev.kyralabs.pingogram.feature.chat.ui.content.largestPhotoSize
import dev.kyralabs.pingogram.feature.chat.ui.content.mediaBox
import dev.kyralabs.pingogram.feature.chat.ui.content.mediaDisplaySize
import dev.kyralabs.pingogram.feature.chat.ui.content.still
import dev.kyralabs.pingogram.feature.chat.ui.privacy.LocalPrivacyHidden
import dev.kyralabs.pingogram.feature.chat.ui.privacy.currentPrivacyCover
import dev.kyralabs.pingogram.feature.chat.ui.privacy.privacyCover
import kotlinx.collections.immutable.ImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A photo, video or GIF of a rich message, as wide as the bubble's content, as tall as its aspect ratio makes it at
 * that width (within `mediaMinSize` and `mediaMaxHeight`, [mediaBox]), cropped to fill it where those limit it,
 * with `medium` corners; its caption below it. Photos load the smallest size that covers the box, dimmed in dark
 * theme as all media in the conversation (`docs/DESIGN_SYSTEM.md` §10), and follow the automatic download rules;
 * videos and GIFs show their still with the play or GIF badge. Spoilers show only the blurred minithumbnail, and so
 * does all of it behind the privacy screen ([LocalPrivacyHidden]).
 *
 * A tap opens the media viewer at it ([ChatEvent.OpenMedia] with its [richMediaId]), which pages through the message's
 * media; it grows into the viewer and shrinks back ([sharedMediaBounds], by that id). A photo that links somewhere
 * ([RichBlock.Photo.url]) opens its link instead, as a link in a text does.
 */
@Composable
internal fun RichMedia(
    block: RichBlock.Media,
    scope: RichScope,
) {
    val shape = MaterialTheme.shapes.medium
    val uriHandler = rememberAppUriHandler()
    val id = richMediaId(scope.messageId, block.index)
    val url = (block as? RichBlock.Photo)?.url?.takeIf { it.isNotBlank() }
    val onEvent = scope.onEvent
    val private = LocalPrivacyHidden.current
    val open =
        remember(id, url, onEvent, uriHandler) {
            { if (url != null) uriHandler.openUri(url) else onEvent(ChatEvent.OpenMedia(id)) }
        }
    val frame =
        Modifier
            .sharedMediaBounds(id, shape, enabled = url == null)
            .clip(shape)
            .clickable(onClickLabel = stringResource(R.string.content_open), onClick = open)
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)) {
        when (block) {
            is RichBlock.Photo -> {
                RichPhoto(block, scope, frame)
            }

            is RichBlock.Video -> {
                RichVideoStill(block.video.still(), block.hasSpoiler || private, isGif = false, frame)
            }

            is RichBlock.Animation -> {
                RichVideoStill(block.animation.still(), block.hasSpoiler || private, isGif = true, frame)
            }
        }
        RichCaptionText(block.caption, scope)
    }
}

/**
 * A rich message's photo in its box, asked for at the size the box really has where that is wider than a bubble's
 * media ([filledMediaRequestSize]); until that is known, its minithumbnail only.
 */
@Composable
private fun RichPhoto(
    block: RichBlock.Photo,
    scope: RichScope,
    modifier: Modifier,
) {
    val sizes = MaterialTheme.sizes
    val largest = largestPhotoSize(block.photo.sizes)
    val width = largest?.width ?: 0
    val height = largest?.height ?: 0
    val boxWidth = remember { mutableIntStateOf(0) }
    val size = filledMediaRequestSize(width, height, boxWidth)
    PhotoImage(
        photo = block.photo,
        displaySize = size ?: DpSize.Zero,
        hidden = block.hasSpoiler || size == null || LocalPrivacyHidden.current,
        modifier =
            modifier
                .mediaBox(
                    width,
                    height,
                    sizes.mediaMaxHeight,
                    sizes.mediaMinSize,
                    sizes.mediaMaxWidth,
                    fillsWidth = true,
                ).onSizeChanged { boxWidth.intValue = it.width },
        downloads = scope.downloads,
        onDownload = { scope.onEvent(ChatEvent.DownloadFile(it)) },
        onCancelDownload = { scope.onEvent(ChatEvent.CancelDownload(it)) },
    )
}

@Composable
private fun RichVideoStill(
    still: VideoStill,
    hidden: Boolean,
    isGif: Boolean,
    modifier: Modifier,
) {
    val sizes = MaterialTheme.sizes
    val size =
        mediaDisplaySize(still.width, still.height, sizes.mediaMaxWidth, sizes.mediaMaxHeight, sizes.mediaMinSize)
    Box(
        modifier.mediaBox(
            still.width,
            still.height,
            sizes.mediaMaxHeight,
            sizes.mediaMinSize,
            sizes.mediaMaxWidth,
            fillsWidth = true,
        ),
    ) {
        VideoThumbnail(still, size, hidden, Modifier.matchParentSize())
        if (isGif) GifBadge(Modifier.align(Alignment.Center)) else PlayBadge(Modifier.align(Alignment.Center))
    }
}

/** Photos and videos together (a collage or a slideshow), one after another, with their [caption] below them. */
@Composable
internal fun RichMediaGroup(
    blocks: ImmutableList<RichBlock>,
    caption: RichCaption,
    scope: RichScope,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        RichBlocks(blocks, scope)
        RichCaptionText(caption, scope)
    }
}

/** A media block's caption in `bodyMedium` and who it credits in `labelMedium`, both in the secondary content color. */
@Composable
private fun RichCaptionText(
    caption: RichCaption,
    scope: RichScope,
) {
    if (caption.isEmpty) return
    val typography = MaterialTheme.typography
    if (caption.text.text.isNotBlank()) {
        RichText(caption.text, scope, typography.bodyMedium, color = scope.colors.secondaryContent)
    }
    if (caption.credit.text.isNotBlank()) {
        RichText(caption.credit, scope, typography.labelMedium, color = scope.colors.secondaryContent)
    }
}

/**
 * A row of buttons sharing its width: tonal buttons (`secondaryContainer`) with their label on one line. Buttons that
 * open a link open it as links in texts do, with the open-in-new symbol; Pingogram offers no other kind here yet, so
 * those show disabled, never a tap that does nothing.
 */
@Composable
internal fun RichButtonRow(block: RichBlock.ButtonRow) {
    val iconSize = MaterialTheme.sizes.inlineIcon
    val uriHandler = rememberAppUriHandler()
    Row(
        modifier = Modifier.fillMaxWidth().privacyCover(currentPrivacyCover(MaterialTheme.typography.labelLarge)),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
    ) {
        block.buttons.forEach { button ->
            val url = (button.type as? InlineKeyboardButtonType.Url)?.url
            FilledTonalButton(
                onClick = { url?.let(uriHandler::openUri) },
                modifier = Modifier.weight(1f),
                enabled = url != null,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.SmallContentPadding,
            ) {
                Text(
                    text = button.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.userContent,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (url != null) {
                    Icon(
                        painter = painterResource(UiR.drawable.ic_open_in_new),
                        contentDescription = null,
                        modifier = Modifier.padding(start = MaterialTheme.spacing.extraSmall).size(iconSize),
                    )
                }
            }
        }
    }
}
