package dev.kyralabs.pingogram.feature.settings.ui.chats

import dev.kyralabs.pingogram.core.domain.repository.ListenSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageMenuSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.MiniAppSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.SwipeToReplySettingsRepository
import javax.inject.Inject

/**
 * The Chats page's Messages settings kept in repositories of their own: whether messages can be listened to ([listen],
 * `REQUIREMENTS.md` FR-X26), whether bots' Mini Apps open ([miniApps], FR-X30), where a message's actions open
 * ([menu], FR-C6) and which way it is swiped to reply ([swipeToReply], FR-X33).
 */
class MessageOptions
    @Inject
    constructor(
        val listen: ListenSettingsRepository,
        val miniApps: MiniAppSettingsRepository,
        val menu: MessageMenuSettingsRepository,
        val swipeToReply: SwipeToReplySettingsRepository,
    )
