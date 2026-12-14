package dev.kyralabs.pingogram.feature.chat.ui.pinned

import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Jump to message" of the pinned messages page, handed to the conversation below it, in memory: the page asks for a
 * message ([request]) and leaves, and the conversation of that chat and topic takes it ([take]) and shows the message,
 * as a tapped reply quote does, then runs what the page's message menu handed over with it ([Jump.then]: replying,
 * editing). A conversation pushed below the page and one in the Chats tab's detail pane alike, as neither is the page's
 * navigation entry; one whose view model was cleared while the page showed takes it as it opens again, and opens there.
 */
@Singleton
class PinnedJumps
    @Inject
    constructor() {
        private val requests = MutableStateFlow<Map<Target, Jump>>(emptyMap())

        /** The jumps waiting, by chat and topic, for a conversation to [take]. */
        internal val waiting: StateFlow<Map<Target, Jump>> = requests.asStateFlow()

        /**
         * Asks the conversation of chat [chatId] (its [topic], if not null) to show message [messageId], then to take
         * [then], the event its own message menu would have sent, if not null.
         */
        fun request(
            chatId: Long,
            topic: MessageTopic?,
            messageId: Long,
            then: ChatEvent? = null,
        ) {
            requests.update { it + (Target(chatId, topic) to Jump(messageId, then)) }
        }

        /** What the conversation of chat [chatId] (its [topic]) should show and do, once; null if nothing waits. */
        fun take(
            chatId: Long,
            topic: MessageTopic?,
        ): Jump? {
            val target = Target(chatId, topic)
            var taken: Jump? = null
            requests.update { waiting ->
                taken = waiting[target]
                waiting - target
            }
            return taken
        }

        /** Message [messageId] to show, then [then] to send to the conversation, if not null. */
        data class Jump(
            val messageId: Long,
            val then: ChatEvent? = null,
        )

        /** A conversation: a chat, or one of its topics or threads. */
        internal data class Target(
            val chatId: Long,
            val topic: MessageTopic?,
        )
    }
