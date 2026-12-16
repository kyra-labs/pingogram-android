package dev.kyralabs.pingogram.feature.chats.ui

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.usecase.CheckMainMiniApp
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck
import dev.kyralabs.pingogram.core.navigation.MiniAppRoute

/** What the user does on the search screen, sent to [SearchViewModel.onEvent]. */
sealed interface SearchEvent {
    /** The search field now holds [query]; it is searched once typing pauses. */
    data class QueryChanged(
        val query: String,
    ) : SearchEvent

    /** The clear button emptied the search field: the suggestions show at once. */
    data object ClearQuery : SearchEvent

    /** A filter chip was chosen: the query is searched again under [filter] at once. */
    data class FilterChanged(
        val filter: SearchFilter,
    ) : SearchEvent

    /** A chat, contact, public chat, recent chat or person was tapped: it opens, and joins the recent chats. */
    data class OpenChat(
        val chatId: Long,
    ) : SearchEvent

    /**
     * An app's "Open" in the Apps tab: bot [botUserId]'s main Mini App opens from chat [chatId] where it may
     * ([CheckMainMiniApp]); otherwise a snackbar says why not.
     */
    data class OpenMiniApp(
        val chatId: Long,
        val botUserId: Long,
    ) : SearchEvent

    /** A message result was tapped: its conversation opens at it. */
    data class OpenMessage(
        val chatId: Long,
        val messageId: Long,
    ) : SearchEvent

    /** Takes chat [chatId] out of the recent chats. */
    data class RemoveRecent(
        val chatId: Long,
    ) : SearchEvent

    /** Empties the recent chats. */
    data object ClearRecents : SearchEvent

    /**
     * The list shows its end, or nearly: the next page of messages or popular apps loads, if there is one and none is
     * loading.
     */
    data object LoadMore : SearchEvent

    /** "Try again": every section that failed, and the page of messages or apps that failed, search again. */
    data object Retry : SearchEvent

    /** Searches the posts of public channels, spending one of the day's free searches. */
    data object SearchPosts : SearchEvent
}

/** One-off effects of [SearchViewModel], handled by the screen once each (`docs/ARCHITECTURE.md`, ViewModels). */
sealed interface SearchEffect {
    /** Open chat [chatId]. */
    data class OpenChat(
        val chatId: Long,
    ) : SearchEffect

    /** Open the conversation of chat [chatId] at message [messageId]. */
    data class OpenMessage(
        val chatId: Long,
        val messageId: Long,
    ) : SearchEffect

    /** Open the Mini App screen ([route]), which asks before anything loads. */
    data class OpenMiniApp(
        val route: MiniAppRoute,
    ) : SearchEffect

    /** Why the Mini App did not open: a snackbar says so, with "Settings" or "Update" where they help. */
    data class MiniAppRefused(
        val refusal: MiniAppCheck.Refusal,
    ) : SearchEffect

    /** Changing the recent chats failed: a snackbar shows the error's text. */
    data class ShowError(
        val error: DomainError,
    ) : SearchEffect
}
