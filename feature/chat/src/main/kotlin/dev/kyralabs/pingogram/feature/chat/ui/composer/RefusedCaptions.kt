package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where a refused caption goes: below the text written meanwhile, or aside until the edit in progress ends. */
enum class CaptionPlace {
    BelowText,
    BehindEdit,
}

/**
 * The captions Telegram refused, oldest first, until each has its place in the composer ([ChatComposer]): below its
 * text, on a line of its own. They are part of the draft meanwhile, and kept in [savedState] for process death.
 */
internal class RefusedCaptions(
    private val savedState: SavedStateHandle,
) {
    /** The captions still without a place. */
    var waiting: List<SentCaption> = restored()
        private set(value) {
            field = value
            savedState[KEY_COUNT] = value.size
            value.forEachIndexed { index, caption ->
                savedState["$KEY_TEXT.$index"] = caption.content.text
                savedState["$KEY_ENTITIES.$index"] = caption.content.savedEntities()
                savedState["$KEY_REMOVED.$index"] = caption.draft.linkPreview?.isDisabled == true
            }
        }

    private val placing = Mutex()

    fun add(caption: SentCaption) {
        waiting += caption
    }

    /** [caption] has its place. */
    fun remove(caption: SentCaption) {
        waiting -= caption
    }

    /** Runs [place] for one caption at a time, in the order they were refused. */
    suspend fun inTurn(place: suspend () -> Unit) = placing.withLock { place() }

    /** [text] with the waiting captions below it. */
    fun below(text: FormattedText): FormattedText = waiting.fold(text) { all, next -> all.joinedBy(next.content) }

    /**
     * The link preview options of [below] a [text] with its [own]: those of the text with the first link, which
     * [firstLink] finds.
     */
    suspend fun optionsBelow(
        text: FormattedText,
        own: LinkPreviewOptions?,
        firstLink: suspend (FormattedText) -> String?,
    ): LinkPreviewOptions? {
        var all = text
        var options = own
        for (next in waiting) {
            if (firstLink(all) != null) break
            options = next.draft.linkPreview
            all = all.joinedBy(next.content)
        }
        return options
    }

    private fun restored(): List<SentCaption> =
        List(savedState[KEY_COUNT] ?: 0) { index ->
            val text = restoredText(savedState["$KEY_TEXT.$index"], savedState["$KEY_ENTITIES.$index"])
            val isRemoved = savedState["$KEY_REMOVED.$index"] ?: false
            val options = LinkPreviewOptions(isDisabled = true).takeIf { isRemoved }
            val content = text ?: FormattedText.Empty
            SentCaption(content, FormattedText.Empty, ComposerDraft(content, replyTo = null, options))
        }

    private companion object {
        const val KEY_COUNT = "chat.refusedCaptions"
        const val KEY_TEXT = "chat.refusedCaption"
        const val KEY_ENTITIES = "chat.refusedCaptionEntities"
        const val KEY_REMOVED = "chat.refusedCaptionPreviewRemoved"
    }
}
