package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.ChatDraft
import dev.kyralabs.pingogram.core.domain.model.DraftContent
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.LinkPreviewOptions
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.ADA
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.chat
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.history
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.message
import dev.kyralabs.pingogram.feature.chat.ui.ChatFixtures.text
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull

/**
 * The chats of the tests on the composer's text as the caption of what the attach menu picks (`REQUIREMENTS.md`
 * FR-C5): TDLib keeps each saved draft and reports it back ([kept]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class TextAsCaptionHarness : ChatViewModelHarness() {
    protected val typed =
        FormattedText(
            "Hello 👋 https://example.com",
            persistentListOf(
                TextEntity(0, 5, TextEntityType.Bold),
                TextEntity(6, 2, TextEntityType.CustomEmoji(WAVE)),
            ),
        )
    protected val noPreview = LinkPreviewOptions(isDisabled = true)

    protected fun draft(
        text: FormattedText = typed,
        options: LinkPreviewOptions? = noPreview,
        replyTo: ReplyTarget? = null,
    ) = ChatDraft(DraftContent.Text(text, options), date = 0, replyTo)

    /** The chat's draft as TDLib has it now. */
    protected var kept: ChatDraft? = null

    protected fun TestScope.privateChat(
        draft: ChatDraft? = null,
        handle: SavedStateHandle = savedState,
    ): ChatViewModel {
        appScope = backgroundScope
        kept = draft
        messages.onSetDraft = { text ->
            val replyTo = messages.draftReplyTargets.last()
            kept =
                draft(text, messages.draftPreviews.last(), replyTo).takeIf { text.text.isNotEmpty() || replyTo != null }
            chats.setChats(chat(draft = kept))
            Outcome.Success(Unit)
        }
        chats.setChats(chat(draft = draft))
        messages.setHistory(ADA, history(message(1), message(2, isOutgoing = true)))
        return viewModel(handle = handle)
    }

    /** The process dies with [viewModel]'s screen stopped, and the chat opens again, with what [handle] kept if set. */
    protected fun TestScope.restarted(
        viewModel: ChatViewModel,
        handle: SavedStateHandle?,
    ): ChatViewModel {
        settle()
        send(viewModel, ChatEvent.Started, ChatEvent.Stopped)
        val saved = SavedStateHandle(handle?.keys().orEmpty().associateWith { handle?.get<Any?>(it) })
        return privateChat(kept, saved)
    }

    protected fun TestScope.settle() {
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    protected fun TestScope.waitForDraftSave() {
        settle()
        advanceTimeBy(ChatComposer.DRAFT_SAVE_DELAY_MILLIS)
        runCurrent()
    }

    protected fun TestScope.write(
        viewModel: ChatViewModel,
        text: FormattedText = typed,
    ) {
        viewModel.composerText.setContent(text)
        settle()
    }

    protected fun TestScope.changeCaption(
        viewModel: ChatViewModel,
        end: String = ", from the lake",
    ): FormattedText {
        viewModel.attachCaption.insert(end)
        settle()
        return viewModel.attachCaption.content
    }

    /** What the composer and the preview hold, and whether the preview is open. */
    protected fun assertHeld(
        viewModel: ChatViewModel,
        field: FormattedText,
        caption: FormattedText,
        isOpen: Boolean,
    ) {
        assertEquals(field, viewModel.composerText.content)
        assertEquals(caption, viewModel.attachCaption.content)
        if (isOpen) assertNotNull(viewModel.state.attachPreview) else assertNull(viewModel.state.attachPreview)
    }

    protected val ChatDraft?.formatted get() = (this?.content as? DraftContent.Text)?.text

    protected val ChatDraft?.options get() = (this?.content as? DraftContent.Text)?.linkPreviewOptions

    protected val ChatViewModel.replyTo get() = (state.composer as ComposerUiState.Available).bar?.messageId

    protected companion object {
        const val WAVE = 77L
        const val PHOTO = "content://a"
        val GALLERY = ChatEvent.AttachMedia(listOf(PHOTO))
        val NOTHING = FormattedText.Empty
    }
}
