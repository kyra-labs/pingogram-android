package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute

/**
 * Whether this event sends a new message to the open chat right away, so a slow mode's wait holds it back
 * ([ChatSendWait]): text (not the save of an edit, [isEditing]), a recording about to start, stickers, GIFs, inline
 * results, attachments, contacts, locations, polls, checklists, a bot's commands and the keyboard buttons that send
 * ([sendsText] for a button that sends its text), and sending a failed message again. A message scheduled for later
 * is not held: Telegram's pages do not say that slow mode applies to it.
 */
internal fun ChatEvent.sendsNow(
    isEditing: Boolean,
    sendsText: (BotKeyboardEvent.Press) -> Boolean,
): Boolean =
    when (this) {
        is ChatEvent.Send -> !isEditing && options.scheduledAt == null

        is ChatEvent.SendAttachments -> options.scheduledAt == null

        is ChatEvent.SendLocation -> options.scheduledAt == null

        is ChatEvent.SendPoll -> options.scheduledAt == null

        is ChatEvent.SendChecklist -> options.scheduledAt == null

        is InlineBotEvent.Send -> options.scheduledAt == null

        is ChatEvent.KeyboardFiles -> route == ReceivedRoute.Sticker

        is BotKeyboardEvent.Press -> sendsText(this)

        is ChatEvent.SendSticker, is ChatEvent.SendAnimation, is ChatEvent.Wave, is ChatEvent.AttachContact,
        is ChatEvent.Resend, is VoiceEvent.Start, is BotEvent.SendCommand, BotEvent.ConfirmCommand, BotEvent.Start,
        BotKeyboardEvent.SharePhone,
        -> true

        else -> false
    }
