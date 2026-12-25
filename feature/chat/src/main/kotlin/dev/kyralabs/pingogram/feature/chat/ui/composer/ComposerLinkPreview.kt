package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreview
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.repository.LinkPreviewRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The preview of the first link in the composer's text (`REQUIREMENTS.md` FR-C5), for its [strip].
 *
 * - **Asking**: Telegram's servers make a preview, so it is asked for only once typing paused for [PAUSE_MILLIS] and
 *   the text's first link changed: one request at a time, the old one cancelled, the last [MAX_ANSWERS] answers
 *   remembered. Nothing is asked or shown where the user may not add previews ([canAdd]) or without a [repository]
 *   (previews), and nothing shows until there is an answer. A link is never logged.
 * - **Removing** ([remove]) keeps the text and lasts until the first link changes or the field is emptied. It goes
 *   with the draft, the message and the edit ([optionsFor]) and survives process death ([savedState]).
 * - **Adopting** ([adopt]): a draft or an edited message brings its own options, and a message its own preview,
 *   which shows at once.
 * - **Away** ([isAway]): while the text is the attach preview's caption, its options are kept, but nothing is asked
 *   or shows over the empty field until it is back.
 */
internal class ComposerLinkPreview(
    private val chatId: Long,
    private val repository: LinkPreviewRepository?,
    private val scope: CoroutineScope,
    private val savedState: SavedStateHandle,
    private val canAdd: Flow<Boolean>,
) {
    private val shown = MutableStateFlow<ComposerLinkStrip?>(null)

    /** What the strip shows; null while there is no preview to show. */
    val strip: StateFlow<ComposerLinkStrip?> = shown.asStateFlow()

    /** Whether the user removed the preview of the first link. */
    var isRemoved: Boolean = savedState[KEY_REMOVED] ?: false
        private set(value) {
            field = value
            savedState[KEY_REMOVED] = value
        }

    /** The options the text came with, and the first link last looked at, in [looked]; unknown until [isLinkKnown]. */
    private var options: LinkPreviewOptions? = null
    private var link: String? = null
    private var looked: FormattedText? = null
    private var isLinkKnown = false
    private var isPaused = false
    private var own: ComposerLinkStrip? = null
    private val answers = LinkedHashMap<String, ComposerLinkStrip?>()
    private var request: Job? = null

    /** [isAway] as a state, so that [follow] sees it change. */
    private val away = mutableStateOf(false)

    /** Whether the text is away as the attach preview's caption, until it is back in the field or gone for good. */
    var isAway: Boolean
        get() = away.value
        set(value) {
            if (value == away.value) return
            away.value = value
            // Back, it is looked at anew, so that its preview shows again; a removed one is so for the link known.
            if (value) {
                hide()
            } else if (!isRemoved) {
                isLinkKnown = false
            }
        }

    /** Whether the user may add link previews in this chat; null until the chat said. */
    private val allowed = MutableStateFlow<Boolean?>(null)

    /** Follows [text] from now on. */
    fun follow(text: ComposerText) {
        scope.launch {
            canAdd.collect {
                allowed.value = it
                if (!it) hide()
            }
        }
        scope.launch {
            snapshotFlow { text.content.takeUnless { isAway } }.collectLatest { content ->
                when {
                    content == null -> {
                        hide()
                    }

                    // An emptied field starts anew, unless a text came back by now; a caption being edited stays one.
                    content.text.isBlank() -> {
                        if (text.isBlank) adopt(options = null, isCaption = isPaused)
                    }

                    else -> {
                        delay(PAUSE_MILLIS)
                        look(content)
                    }
                }
            }
        }
    }

    /**
     * The field was filled with a text that has [options] of its own (a draft, an edited message, null for none),
     * and, for a message, its [preview], which shows at once. With [isCaption] the text is a caption, which has no
     * preview.
     */
    fun adopt(
        options: LinkPreviewOptions?,
        preview: LinkPreview? = null,
        isCaption: Boolean = false,
    ) {
        request?.cancel()
        away.value = false
        this.options = options
        link = null
        isLinkKnown = false
        isPaused = isCaption
        isRemoved = options?.isDisabled == true
        own = preview?.takeIf { !isRemoved && !isCaption && allowed.value == true }?.let(::ComposerLinkStrip)
        shown.value = own
    }

    /** The field holds a text whose [options] were not known when it was filled (after process death). */
    fun keep(options: LinkPreviewOptions?) {
        this.options = options
    }

    /** The link whose preview the user removed, once it was looked at; null otherwise. */
    val removedLink: String? get() = link.takeIf { isRemoved }

    /** The text's own options with whether the preview is removed, as they are now; null for Telegram's default. */
    fun current(): LinkPreviewOptions? = options.removed(isRemoved)

    /** Finds a text's first link, as Telegram sees it; null for none. */
    val firstLink: suspend (FormattedText) -> String? = { content -> repository?.firstLink(content) }

    /** The strip's close button: the preview is removed, the text stays. */
    fun remove() {
        if (shown.value == null) return
        isRemoved = true
        hide()
    }

    private fun hide() {
        request?.cancel()
        shown.value = null
    }

    /**
     * The link preview options [content] is saved or sent with, as they are now: the text's own, and no preview
     * while the user removed it and the first link is still the one it was removed for. Called later, it still
     * answers for now.
     */
    fun optionsFor(content: FormattedText): suspend () -> LinkPreviewOptions? {
        val kept = options?.forText(content.text)?.copy(isDisabled = false)?.takeUnless { it == LinkPreviewOptions() }
        if (!isRemoved) return { kept }
        val about = link
        val isSure = !isLinkKnown || content == looked
        return {
            val still = isSure || repository?.firstLink(content) == about
            if (still) (kept ?: LinkPreviewOptions()).copy(isDisabled = true) else kept
        }
    }

    private suspend fun look(content: FormattedText) {
        // Where previews may not be added nothing is asked or shown, and what the text came with stays as it is.
        if (isPaused || allowed.filterNotNull().first() != true) return hide()
        val first = repository?.firstLink(content)
        val isSame = isLinkKnown && first == link
        // A text that came with its options keeps them as it came, with or without a link; a change from then on
        // starts anew.
        if (!isSame && isLinkKnown) isRemoved = false
        link = first
        looked = content
        isLinkKnown = true
        if (isSame) return
        request?.cancel()
        own?.let { if (first != null) remember(first, it) }
        own = null
        shown.value = if (first == null || isRemoved) null else answers[first]
        if (first != null && !isRemoved && first !in answers) request = scope.launch { ask(first, content) }
    }

    private suspend fun ask(
        first: String,
        content: FormattedText,
    ) {
        val answer = repository?.preview(chatId, content, options) as? Outcome.Success ?: return
        val strip = answer.value?.let(::ComposerLinkStrip)
        remember(first, strip)
        if (link == first && !isRemoved) shown.value = strip
    }

    private fun remember(
        first: String,
        strip: ComposerLinkStrip?,
    ) {
        answers.remove(first)
        answers[first] = strip
        if (answers.size > MAX_ANSWERS) answers.remove(answers.keys.first())
    }

    companion object {
        /** How long typing pauses before the text's first link is looked at. */
        const val PAUSE_MILLIS = 500L

        /** Whether the preview is removed, for process death. */
        const val KEY_REMOVED = "chat.composerLinkPreviewRemoved"

        private const val MAX_ANSWERS = 8
    }
}
