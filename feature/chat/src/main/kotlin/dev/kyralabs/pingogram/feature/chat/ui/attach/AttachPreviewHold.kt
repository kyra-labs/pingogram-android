package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.kyralabs.pingogram.core.ui.component.RefusalLine
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.preview.AttachPreviewData

// What holds the attach preview's send button, and the line that says so.

/** Every item is ready, and Telegram takes a [caption] of this length; a replacement has none of its own. */
internal fun AttachPreview.canGoWith(caption: ComposerText): Boolean = isReady && (isReplacement || !caption.isTooLong)

/**
 * The line above the caption while something holds the send button: an edit that could not be applied, first, or a
 * [caption] that is too long. Screen readers announce that once and find the number, which changes with every key, in
 * the line. A scope of its own for the same reason.
 */
@Composable
internal fun WhyItWaits(
    preview: AttachPreview,
    caption: ComposerText,
) {
    val excess = if (preview.isReplacement || preview.hasFailedEdit) 0 else caption.excess
    RefusalLine(
        refusal =
            when {
                preview.hasFailedEdit -> UiText.resource(R.string.attach_edit_failed)
                excess > 0 -> UiText.plural(R.plurals.attach_caption_too_long, excess, excess)
                else -> null
            },
        announcement = if (excess > 0) UiText.resource(R.string.attach_caption_too_long_announcement) else null,
    )
}

@PingogramPreviews
@Composable
private fun LongCaptionPreview() {
    PingogramPreview {
        WhyItWaits(AttachPreviewData.gif, remember { AttachPreviewData.longCaption() })
    }
}
