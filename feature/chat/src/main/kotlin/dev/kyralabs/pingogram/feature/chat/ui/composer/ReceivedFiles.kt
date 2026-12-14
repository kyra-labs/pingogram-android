package dev.kyralabs.pingogram.feature.chat.ui.composer

import android.content.ClipData
import android.content.ClipDescription
import android.os.Bundle
import android.view.inputmethod.InputContentInfo
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.core.os.BundleCompat
import dev.kyralabs.pingogram.core.domain.model.SharedContent
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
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
 * What the keyboard inserts goes to [onKeyboardFiles] instead, on its way as [receivedRoute] says, with the keyboard's
 * read grant on it ([keyboardGrant]) held until it is copied.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.composerContentReceiver(
    enabled: Boolean,
    onReceiveFiles: (uris: List<String>, isMedia: Boolean) -> Unit,
    onKeyboardFiles: (ChatEvent.KeyboardFiles) -> Unit,
): Modifier {
    if (!enabled) return this
    val currentOnReceiveFiles by rememberUpdatedState(onReceiveFiles)
    val currentOnKeyboardFiles by rememberUpdatedState(onKeyboardFiles)
    val listener =
        remember {
            ReceiveContentListener { transferableContent ->
                val clip = transferableContent.clipEntry.clipData
                val files = receivedFiles(clip)
                val fromKeyboard = transferableContent.source == TransferableContent.Source.Keyboard
                if (files != null && fromKeyboard) {
                    val route = receivedRoute(files, clip.description.mimeTypes(), fromKeyboard = true)
                    val grant = keyboardGrant(transferableContent.platformTransferableContent?.extras)
                    currentOnKeyboardFiles(ChatEvent.KeyboardFiles(files.uris, files.isMedia, route, grant))
                } else if (files != null) {
                    currentOnReceiveFiles(files.uris, files.isMedia)
                }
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

/** Where files received on the composer go ([receivedRoute]). */
internal enum class ReceivedRoute {
    /** Sent at once as a sticker, once its image proves to have transparent pixels; else to the attach preview. */
    Sticker,

    /** Opened in the attach preview, to be sent from there. */
    Preview,
}

/**
 * Where [files] of [mimeTypes] received on the composer go (design choice A1): one PNG or WebP image the keyboard
 * inserted ([fromKeyboard]) may be one of its stickers; anything pasted, a keyboard's GIF or JPEG, or several files
 * open in the attach preview.
 */
internal fun receivedRoute(
    files: ReceivedFiles,
    mimeTypes: List<String>,
    fromKeyboard: Boolean,
): ReceivedRoute {
    val stickerType = mimeTypes.isNotEmpty() && mimeTypes.all { it.lowercase() in STICKER_TYPES }
    return if (fromKeyboard && files.uris.size == 1 && stickerType) ReceivedRoute.Sticker else ReceivedRoute.Preview
}

/**
 * The keyboard's read grant on what it inserted, from Compose's [extras] for it: Compose asks for the grant
 * (`InputContentInfo.requestPermission`) before handing the content over and never gives it back, so it would last
 * only as long as the `InputContentInfo` is not collected. Held by the returned grant, it lasts until
 * [ContentGrant.release]; null when [extras] hold no `InputContentInfo`.
 */
internal fun keyboardGrant(extras: Bundle?): ContentGrant? =
    extras
        ?.let { BundleCompat.getParcelable(it, INPUT_CONTENT_INFO, InputContentInfo::class.java) }
        ?.let { info -> ContentGrant { info.releasePermission() } }

/** A read grant on received content, held until [release]. */
internal fun interface ContentGrant {
    fun release()
}

/** The MIME types [ClipDescription] lists. */
private fun ClipDescription.mimeTypes(): List<String> = (0 until mimeTypeCount).mapNotNull { getMimeType(it) }

/** The types a keyboard's sticker comes in: still images that can have transparency. */
private val STICKER_TYPES = setOf("image/png", "image/webp")

/** The key under which Compose puts the keyboard's `InputContentInfo` in a received content's extras. */
private const val INPUT_CONTENT_INFO = "EXTRA_INPUT_CONTENT_INFO"

private const val CONTENT_SCHEME = "content"
