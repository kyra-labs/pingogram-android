package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.effectsEnter
import dev.kyralabs.pingogram.core.ui.theme.effectsExit
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.content.GifBadge
import dev.kyralabs.pingogram.feature.chat.ui.content.MediaLabel
import dev.kyralabs.pingogram.feature.chat.ui.content.PlayBadge
import dev.kyralabs.pingogram.feature.chat.ui.content.documentKind
import dev.kyralabs.pingogram.feature.chat.ui.content.mediaDurationText
import dev.kyralabs.pingogram.feature.chat.ui.preview.AttachPreviewData
import java.io.File
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A photo, video or GIF of the attach preview ([AttachPreviewSheet]), [position] of [count]: its square thumbnail, or
 * a loading indicator while it is prepared or its edit applied, and its remove button at the top end; a photo, with
 * [onEdit], an edit button beside it, which gets the item's key, and an "Edited" mark at the bottom start once edited
 * (`docs/adr/0054-photo-editor.md` §4). One whose edit could not be applied has the error icon in its middle, and a
 * tap on it edits it again. What comes and goes fades, and moves nothing. Screen readers hear "Photo 2 of 3", "Photo
 * 2 of 3, edited", "Photo 2 of 3, edits not applied", "Video 1 of 2, 0:12" or "GIF 3 of 3".
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediaPreviewItem(
    item: PreviewItem,
    position: Int,
    count: Int,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: ((key: Long) -> Unit)? = null,
) {
    val size = MaterialTheme.sizes.attachmentPreview
    val ready = item as? PreviewItem.Ready
    val attachment = ready?.attachment
    val shown = mediaItemDescription(attachment, position, count)
    val editFailed = ready?.editFailed == true
    val description =
        when {
            editFailed -> stringResource(R.string.attach_item_edit_failed, shown)
            ready?.edited != null -> stringResource(R.string.attach_item_edited, shown)
            else -> shown
        }
    val enter = effectsEnter(MaterialTheme.motionScheme)
    val exit = effectsExit(MaterialTheme.motionScheme)
    Box(modifier.size(size)) {
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .then(if (editFailed && onEdit != null) Modifier.editsAgain { onEdit(item.key) } else Modifier)
                    .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            MediaThumbnail(attachment, size)
            AnimatedVisibility(ready?.isApplying == true, enter = enter, exit = exit) {
                // In its container, as it is over the photo (Material's rule), whose colors could be the indicator's.
                ContainedLoadingIndicator()
            }
            AnimatedVisibility(editFailed, enter = enter, exit = exit) { EditFailedMark() }
        }
        AnimatedVisibility(
            visible = ready?.edited != null,
            modifier = Modifier.align(Alignment.BottomStart).padding(MaterialTheme.spacing.small),
            enter = enter,
            exit = exit,
        ) {
            MediaLabel(text = stringResource(R.string.attach_edited))
        }
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(MaterialTheme.spacing.extraSmall),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        ) {
            // Not while its edit is applied: the editor would open on what is about to change.
            AnimatedVisibility(onEdit != null && ready?.isApplying == false, enter = enter, exit = exit) {
                OverlayIconButton(
                    UiR.drawable.ic_edit,
                    stringResource(R.string.attach_edit, shown),
                ) { onEdit?.invoke(item.key) }
            }
            OverlayIconButton(UiR.drawable.ic_close, stringResource(R.string.attach_remove, shown), onRemove)
        }
    }
}

/** A tap edits the photo again, which screen readers say. */
@Composable
private fun Modifier.editsAgain(onEdit: () -> Unit): Modifier =
    clickable(onClickLabel = stringResource(R.string.attach_edit_again), role = Role.Button, onClick = onEdit)

/** The error icon on an `errorContainer` circle, over a photo whose edit could not be applied. Decorative. */
@Composable
private fun EditFailedMark() {
    Box(
        modifier =
            Modifier
                .size(MaterialTheme.sizes.contentIcon)
                .background(MaterialTheme.colorScheme.errorContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_error),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

/** A small button over the thumbnail, on a `mediaOverlay` circle: "Edit" and "Remove". */
@Composable
private fun OverlayIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.pingogramColors
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier.size(IconButtonDefaults.extraSmallContainerSize()),
        shapes = IconButtonDefaults.shapes(),
        colors =
            IconButtonDefaults.filledIconButtonColors(
                containerColor = colors.mediaOverlay,
                contentColor = colors.onMediaOverlay,
            ),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = label,
            modifier = Modifier.size(IconButtonDefaults.extraSmallIconSize),
        )
    }
}

/** What screen readers hear for [attachment], [position] of [count]; [attachment] is null while it is prepared. */
@Composable
private fun mediaItemDescription(
    attachment: Attachment?,
    position: Int,
    count: Int,
): String =
    when (attachment) {
        null -> {
            stringResource(R.string.attach_item_preparing, position, count)
        }

        is Attachment.Photo -> {
            stringResource(R.string.attach_item_photo, position, count)
        }

        is Attachment.Video -> {
            stringResource(R.string.attach_item_video, position, count, mediaDurationText(attachment.duration))
        }

        is Attachment.Document -> {
            if (attachment.isGif) {
                stringResource(R.string.attach_item_gif, position, count)
            } else {
                stringResource(R.string.attach_item_file, attachment.fileName)
            }
        }
    }

/**
 * The thumbnail of [attachment] at [size]: the photo, the video's still with a play badge and its length, or a GIF's
 * first frame with the GIF badge; a loading indicator while it is prepared, and its kind's icon for another file.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.MediaThumbnail(
    attachment: Attachment?,
    size: Dp,
) {
    when (attachment) {
        null -> {
            LoadingIndicator()
        }

        is Attachment.Photo -> {
            PreviewImage(attachment.path, size, Modifier.matchParentSize())
        }

        is Attachment.Video -> {
            attachment.thumbnail?.let { PreviewImage(it.path, size, Modifier.matchParentSize()) }
            PlayBadge()
            MediaLabel(
                text = mediaDurationText(attachment.duration),
                modifier = Modifier.align(Alignment.BottomStart).padding(MaterialTheme.spacing.small),
            )
        }

        is Attachment.Document -> {
            if (attachment.isGif) {
                // Coil has no animated decoder here, so the GIF shows its first frame, still.
                PreviewImage(attachment.path, size, Modifier.matchParentSize())
                GifBadge()
            } else {
                Icon(
                    painter = painterResource(documentKind(attachment.fileName, attachment.mimeType).icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Whether this file is a GIF, which goes as a file since Android cannot decode it as a photo or a video. */
private val Attachment.Document.isGif: Boolean
    get() = mimeType.equals(GIF_TYPE, ignoreCase = true)

private const val GIF_TYPE = "image/gif"

/** The image file at [path], decoded by Coil at [size] (`docs/PERFORMANCE.md` §4), cropped to fill. Decorative. */
@Composable
private fun PreviewImage(
    path: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalPlatformContext.current
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val request =
        remember(context, path, sizePx) {
            ImageRequest
                .Builder(context)
                .data(File(path))
                .size(sizePx)
                .build()
        }
    AsyncImage(model = request, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

@PingogramPreviews
@Composable
private fun MediaPreviewItemEditFailedPreview() {
    PingogramPreview {
        MediaPreviewItem(
            item = AttachPreviewData.editFailed.items[1],
            position = 2,
            count = 3,
            onRemove = {},
            modifier = Modifier.padding(MaterialTheme.spacing.large),
            onEdit = {},
        )
    }
}

@PingogramPreviews
@Composable
private fun MediaPreviewItemGifPreview() {
    PingogramPreview {
        MediaPreviewItem(
            item = AttachPreviewData.gif.items.last(),
            position = 2,
            count = 2,
            onRemove = {},
            modifier = Modifier.padding(MaterialTheme.spacing.large),
        )
    }
}
