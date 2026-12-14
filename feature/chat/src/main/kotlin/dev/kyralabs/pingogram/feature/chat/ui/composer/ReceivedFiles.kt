package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.content.ClipData
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.feature.chat.ui.drop.isFileType
import dev.kyralabs.pingogram.feature.chat.ui.drop.isMediaType

/**
 * The `content://` [uris] pulled from pasted or keyboard-inserted clipboard content, and whether every file type in
 * the clip is an image or video ([isMedia]) so the attach preview opens them as media rather than documents.
 */
internal data class ReceivedFiles(
    val uris: List<String>,
    val isMedia: Boolean,
)

/**
 * Accepts pasted or keyboard-inserted images, GIFs and files on the composer field ([enabled]) and hands their
 * `content://` URIs to [onReceiveFiles], leaving plain text for the field itself to paste.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.composerContentReceiver(
    enabled: Boolean,
    onReceiveFiles: (uris: List<String>, isMedia: Boolean) -> Unit,
): Modifier {
    if (!enabled) return this
    val currentOnReceiveFiles by rememberUpdatedState(onReceiveFiles)
    val listener =
        remember {
            ReceiveContentListener { transferableContent ->
                val files = receivedFiles(transferableContent.clipEntry.clipData)
                if (files != null) currentOnReceiveFiles(files.uris, files.isMedia)
                transferableContent.consume { item -> item.uri?.scheme == CONTENT_SCHEME }
            }
        }
    return contentReceiver(listener)
}

/**
 * Pulls up to [SharedContent.MAX_FILES] `content://` URIs from [clip], or null when [clip] holds none (plain text).
 */
internal fun receivedFiles(clip: ClipData): ReceivedFiles? {
    val uris =
        (0 until clip.itemCount)
            .mapNotNull { index -> clip.getItemAt(index)?.uri?.takeIf { it.scheme == CONTENT_SCHEME } }
            .map { it.toString() }
            .take(SharedContent.MAX_FILES)
    if (uris.isEmpty()) return null
    val description = clip.description
    val fileTypes =
        (0 until description.mimeTypeCount)
            .mapNotNull { description.getMimeType(it) }
            .filter(::isFileType)
    return ReceivedFiles(uris, fileTypes.isNotEmpty() && fileTypes.all(::isMediaType))
}

private const val CONTENT_SCHEME = "content"
