package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.TextQuote
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReplaceMedia

/**
 * Where the message actions ([ChatMessageActions]) start a reply or an edit: the conversation's composer, or, on the
 * pinned messages page, which has none, the conversation below it, handed the action over.
 */
internal interface MessageDrafts {
    /** The next message replies to message [messageId], quoting [quote] of its text if not null. */
    fun reply(
        messageId: Long,
        quote: TextQuote? = null,
    )

    /** Edits [message], its media replaceable from [replace]'s picker if not null. */
    fun edit(
        message: Message,
        replace: ReplaceMedia? = null,
    )
}
