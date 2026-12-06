package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.feature.chat.ui.keyword.KeywordMatchViewModel
import dev.kyralabs.pingogram.feature.chat.ui.keyword.KeywordShown
import dev.kyralabs.pingogram.feature.chat.ui.keyword.rememberKeywordMatchSlot
import dev.kyralabs.pingogram.feature.chat.ui.menu.ChatMenuViewModel
import dev.kyralabs.pingogram.feature.chat.ui.welcome.WelcomePackViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// The conversation's view models only some of its conversations use, made only in those (ConversationRoute).

/**
 * The welcome pack's view model, in the chat's own conversation: a topic's or thread's is not where a new member
 * lands.
 */
@Composable
internal fun welcomeViewModel(
    chatId: Long,
    topic: MessageTopic?,
): WelcomePackViewModel? =
    if (topic == null) {
        hiltViewModel<WelcomePackViewModel, WelcomePackViewModel.Factory>(key = "welcome-$chatId") { it.create(chatId) }
    } else {
        null
    }

/**
 * The keyword match view model where a keyword alert opened chat [chatId] at its message [messageId]; none opened
 * anywhere else, or in a topic's or thread's conversation, where there is no match to show.
 */
@Composable
internal fun keywordMatchViewModel(
    chatId: Long,
    messageId: Long?,
    topic: MessageTopic?,
): KeywordMatchViewModel? =
    if (messageId != null && topic == null) {
        hiltViewModel<KeywordMatchViewModel, KeywordMatchViewModel.Factory>(key = "keyword-$chatId-$messageId") {
            it.create(chatId, messageId)
        }
    } else {
        null
    }

/** The view model of "More options"' own items, which end it in the chat's own conversation only. */
@Composable
internal fun menuViewModel(
    chatId: Long,
    topic: MessageTopic?,
): ChatMenuViewModel? =
    if (topic == null) {
        hiltViewModel<ChatMenuViewModel, ChatMenuViewModel.Factory>(key = "menu-$chatId") { it.create(chatId) }
    } else {
        null
    }

/**
 * The bar of [match]'s keyword matches ([rememberKeywordMatchSlot]), each step shown in [conversation] as a tapped
 * reply quote's message, and the match it shows marking its word in its bubble; none without [match].
 */
@Composable
internal fun rememberKeywordMatch(
    match: KeywordMatchViewModel?,
    conversation: ChatViewModel,
): (@Composable (PaddingValues) -> Unit)? {
    LaunchedEffect(match, conversation) {
        match ?: return@LaunchedEffect
        match.bar
            .map { bar -> bar?.let { KeywordShown(it.messageId, it.word) } }
            .distinctUntilChanged()
            .collect { conversation.onEvent(ChatEvent.KeywordMatchShown(it)) }
    }
    return match?.let { rememberKeywordMatchSlot(it) { id -> conversation.onEvent(ChatEvent.OpenReply(id)) } }
}
