package dev.kyralabs.pingogram.feature.chats.ui.downloads

import android.content.Context
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.domain.model.DownloadKind
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.image.BlurredMinithumbnail
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.feature.chats.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A file of the Downloads page (`docs/DESIGN_SYSTEM.md` §6 "Downloads"): its picture's blurred minithumbnail or its
 * kind's symbol, its name, its chat with its progress or, once downloaded, its size and when it finished, and while
 * it downloads pause or resume inside a ring at its progress. A tap shows it in its chat; screen readers hear it as
 * one item with pause or resume, "Remove from downloads" and "Delete from phone" as its custom actions.
 */
@Composable
internal fun DownloadFileRow(
    row: DownloadRow,
    shapes: ListItemShapes,
    onEvent: (DownloadsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val name = row.entry.name.ifEmpty { stringResource(row.entry.kind.label) }
    val amount = row.amount(context)
    val detail = row.detail(amount)
    val description = row.description(name, amount)
    val showInChat = stringResource(R.string.downloads_show_in_chat)
    val toggle = stringResource(if (row.entry.isPaused) R.string.downloads_resume else R.string.downloads_pause)
    val open = { onEvent(DownloadsEvent.Open(row)) }
    val setPaused = { onEvent(DownloadsEvent.SetPaused(row.fileId, !row.entry.isPaused)) }
    val actions = rowActions(row, toggle, onEvent)
    SegmentedListItem(
        onClick = open,
        shapes = shapes,
        modifier =
            modifier.clearAndSetSemantics {
                contentDescription = description
                onClick(showInChat) {
                    open()
                    true
                }
                customActions = actions
            },
        leadingContent = { DownloadPreview(row) },
        supportingContent = {
            Text(
                text = detail,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium.userContent,
            )
        },
        trailingContent =
            if (row.entry.isCompleted) {
                null
            } else {
                { PauseResumeButton(row, toggle, setPaused) }
            },
    ) {
        Text(
            text = name,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
            style = MaterialTheme.typography.bodyLarge.userContent,
        )
    }
}

/** The row's second line: its chat, then its progress ("Paused · …" while paused) or its size and when it finished. */
@Composable
private fun DownloadRow.detail(amount: String): String =
    when {
        entry.isCompleted -> {
            stringResource(R.string.downloads_detail_finished, chatTitle, amount, finished)
        }

        entry.isPaused -> {
            val paused = stringResource(R.string.downloads_paused_progress, amount)
            stringResource(R.string.downloads_detail, chatTitle, paused)
        }

        else -> {
            stringResource(R.string.downloads_detail, chatTitle, amount)
        }
    }

/** The row as screen readers hear it: the file's [name], its chat, [amount] and whether it downloads. */
@Composable
private fun DownloadRow.description(
    name: String,
    amount: String,
): String =
    when {
        entry.isCompleted -> stringResource(R.string.downloads_a11y_downloaded, name, chatTitle, amount, finished)
        entry.isPaused -> stringResource(R.string.downloads_a11y_paused, name, chatTitle, amount)
        else -> stringResource(R.string.downloads_a11y_downloading, name, chatTitle, amount)
    }

/**
 * What screen readers offer on a row besides showing it in its chat: pause or resume ([toggle]) while it downloads,
 * then "Remove from downloads" and "Delete from phone", each asking first.
 */
@Composable
private fun rowActions(
    row: DownloadRow,
    toggle: String,
    onEvent: (DownloadsEvent) -> Unit,
): List<CustomAccessibilityAction> {
    fun action(
        label: String,
        event: DownloadsEvent,
    ) = CustomAccessibilityAction(label) {
        onEvent(event)
        true
    }
    val remove = stringResource(R.string.downloads_remove_from_downloads)
    val delete = stringResource(R.string.downloads_delete_from_phone)
    return listOfNotNull(
        action(toggle, DownloadsEvent.SetPaused(row.fileId, !row.entry.isPaused)).takeUnless { row.entry.isCompleted },
        action(remove, DownloadsEvent.RemoveFile(row, deleteFromPhone = false)),
        action(delete, DownloadsEvent.RemoveFile(row, deleteFromPhone = true)),
    )
}

/**
 * The row's start, `avatarMedium` wide: a picture's blurred minithumbnail with `medium` corners, or the kind's symbol
 * on a `primaryContainer` circle as files show in chats, as wide. Decorative.
 */
@Composable
private fun DownloadPreview(row: DownloadRow) {
    val colors = MaterialTheme.colorScheme
    val minithumbnail = row.entry.minithumbnail
    Box(Modifier.size(MaterialTheme.sizes.avatarMedium), contentAlignment = Alignment.Center) {
        if (minithumbnail != null) {
            BlurredMinithumbnail(
                minithumbnail = minithumbnail,
                fallback = colors.surfaceContainerHighest,
                modifier = Modifier.matchParentSize().clip(MaterialTheme.shapes.medium),
            )
        } else {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(row.entry.kind.icon), contentDescription = null, tint = colors.onPrimaryContainer)
            }
        }
    }
}

/** Pause or resume ([label]) inside a ring at the file's progress, its wave still while paused. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PauseResumeButton(
    row: DownloadRow,
    label: String,
    onClick: () -> Unit,
) {
    val progress = row.progress
    Box(Modifier.size(WavyProgressIndicatorDefaults.CircularContainerSize), contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { progress },
            modifier = Modifier.matchParentSize(),
            amplitude = if (row.entry.isPaused) Still else WavyProgressIndicatorDefaults.indicatorAmplitude,
        )
        IconButton(onClick = onClick, shapes = IconButtonDefaults.shapes()) {
            val icon = if (row.entry.isPaused) UiR.drawable.ic_play_arrow_filled else UiR.drawable.ic_pause_filled
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

/** What came of the file so far, from 0 to 1. */
private val DownloadRow.progress: Float
    get() =
        (state as? FileState.Downloading)?.progress
            ?: if (entry.size > 0) (entry.onPhone.toFloat() / entry.size).coerceIn(0f, 1f) else 0f

/** "1.2 MB of 4.5 MB" while it downloads or waits paused, its size once downloaded. */
private fun DownloadRow.amount(context: Context): String {
    val downloading = state as? FileState.Downloading
    val total = Formatter.formatShortFileSize(context, downloading?.size?.takeIf { it > 0 } ?: entry.size)
    if (entry.isCompleted) return total
    val done = Formatter.formatShortFileSize(context, downloading?.downloadedSize ?: entry.onPhone)
    return context.getString(R.string.downloads_progress, done, total)
}

/** What a file without a name is called. */
private val DownloadKind.label: Int
    get() =
        when (this) {
            DownloadKind.Photo -> R.string.downloads_kind_photo
            DownloadKind.Video -> R.string.downloads_kind_video
            DownloadKind.Animation -> R.string.downloads_kind_gif
            DownloadKind.Document -> R.string.downloads_kind_file
            DownloadKind.Audio -> R.string.downloads_kind_audio
            DownloadKind.VoiceNote -> R.string.downloads_kind_voice
            DownloadKind.VideoNote -> R.string.downloads_kind_video_note
        }

/** The symbol of a file without a picture, as the chat's documents and shared media show them. */
@get:DrawableRes
private val DownloadKind.icon: Int
    get() =
        when (this) {
            DownloadKind.Photo -> UiR.drawable.ic_image_filled
            DownloadKind.Video -> UiR.drawable.ic_video_file_filled
            DownloadKind.Animation -> UiR.drawable.ic_gif_box
            DownloadKind.Document -> UiR.drawable.ic_description_filled
            DownloadKind.Audio -> UiR.drawable.ic_audio_file_filled
            DownloadKind.VoiceNote -> UiR.drawable.ic_mic_filled
            DownloadKind.VideoNote -> UiR.drawable.ic_videocam
        }

/** A wave held flat. */
private val Still: (Float) -> Float = { 0f }
